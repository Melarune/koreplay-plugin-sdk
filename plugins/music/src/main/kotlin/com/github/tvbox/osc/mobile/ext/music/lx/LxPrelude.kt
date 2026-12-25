package com.github.tvbox.osc.mobile.ext.music.lx

/**
 * 注入到 QuickJS 的 LX 运行时前导脚本。
 *
 * 设计要点：
 * - 网络请求由宿主 `__host_request(url, optsJson)` 同步完成，但 `lx.request` 会先排入定时器队列，
 *   由 `__jlx.tick()` 驱动执行，避免脚本顶层的初始化探测卡住脚本求值被判“初始化失败”；
 * - 定时器保存在 JS 数组中，由宿主轮询 `__jlx.tick()` 驱动执行；
 * - 取链结果通过 `__jlx.callMusicUrl` 写入内部 state，宿主轮询 `__jlx.tick()` 读取快照；
 * - 补充 Buffer / URL / TextEncoder 等全局对象与 ES2021 常用方法，兼容较新的第三方 LX 脚本。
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
  // QuickJS wrapper 自带一个 console，但它的 stdout 默认会抛
  // "When invoke console stuff, you should be set a stdout of platform to console.stdout"。
  // 必须无条件覆盖整个 console 对象，脚本里的 console.log（包括初始化阶段）才能正常输出。
  var consoleLog = function () { hostLog('info', Array.prototype.slice.call(arguments).map(fmtArg).join(' ')); };
  var consoleError = function () { hostLog('error', Array.prototype.slice.call(arguments).map(fmtArg).join(' ')); };
  globalThis.console = {
    stdout: function (level, msg) { hostLog(String(level || 'info'), String(msg)); },
    log: consoleLog,
    info: consoleLog,
    debug: consoleLog,
    dir: consoleLog,
    table: consoleLog,
    trace: consoleLog,
    warn: function () { hostLog('warn', Array.prototype.slice.call(arguments).map(fmtArg).join(' ')); },
    error: consoleError,
    assert: function (cond) { if (!cond) consoleError.apply(null, Array.prototype.slice.call(arguments, 1)); },
    group: consoleLog,
    groupCollapsed: consoleLog,
    groupEnd: function () {},
    time: function () {},
    timeLog: function () {},
    timeEnd: function () {},
    count: function () {},
    countReset: function () {},
    clear: function () {}
  };

  var TYPED_SLICE = Uint8Array.prototype.slice;
  var TYPED_SUBARRAY = Uint8Array.prototype.subarray;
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
      var c = bytes[i++] & 255;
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
    if (data === undefined || data === null) return [];
    if (typeof data === 'string') return utf8Encode(data);
    if (typeof data === 'number') return [data & 255];
    if (typeof data.length === 'number') {
      var out = [];
      for (var i = 0; i < data.length; i++) out.push((data[i] || 0) & 255);
      return out;
    }
    if (data instanceof ArrayBuffer) {
      var view = new Uint8Array(data);
      var ab = [];
      for (var j = 0; j < view.length; j++) ab.push(view[j]);
      return ab;
    }
    return [];
  }
  function makeBuffer(bytes) {
    var arr = new Uint8Array(bytes && bytes.length ? bytes : 0);
    arr._isBuffer = true;
    arr.toString = function (encoding, start, end) {
      var enc = String(encoding || 'utf8').toLowerCase().replace(/-/g, '');
      var s = start == null ? 0 : (start | 0);
      if (s < 0) s = 0;
      var e = end == null ? arr.length : (end | 0);
      if (e > arr.length) e = arr.length;
      var out = [];
      for (var i = s; i < e; i++) out.push(arr[i]);
      if (enc === 'base64') return bytesToB64(out);
      if (enc === 'hex') return bytesToHex(out);
      if (enc === 'latin1' || enc === 'binary' || enc === 'ascii') {
        var latin = '';
        for (var j = 0; j < out.length; j++) latin += String.fromCharCode(out[j]);
        return latin;
      }
      return utf8Decode(out);
    };
    arr.toJSON = function () {
      var list = [];
      for (var i = 0; i < arr.length; i++) list.push(arr[i]);
      return { type: 'Buffer', data: list };
    };
    arr.equals = function (other) {
      var o = toBytes(other);
      if (o.length !== arr.length) return false;
      for (var i = 0; i < arr.length; i++) if ((arr[i] & 255) !== (o[i] & 255)) return false;
      return true;
    };
    arr.compare = function (other) {
      var o = toBytes(other);
      var n = Math.min(arr.length, o.length);
      for (var i = 0; i < n; i++) {
        if (arr[i] !== o[i]) return arr[i] < o[i] ? -1 : 1;
      }
      return arr.length === o.length ? 0 : (arr.length < o.length ? -1 : 1);
    };
    arr.slice = function (start, end) { return makeBuffer(TYPED_SLICE.call(arr, start, end)); };
    arr.subarray = function (start, end) { return makeBuffer(TYPED_SUBARRAY.call(arr, start, end)); };
    arr.copy = function (target, targetStart, start, end) {
      var dst = target;
      var ts = targetStart == null ? 0 : (targetStart | 0);
      var s = start == null ? 0 : (start | 0);
      var e = end == null ? arr.length : (end | 0);
      for (var i = s; i < e && ts < dst.length; i++, ts++) dst[ts] = arr[i];
      return ts;
    };
    arr.write = function (str, offset, length, encoding) {
      var enc = typeof length === 'string' ? length : encoding;
      var off = offset == null ? 0 : (offset | 0);
      var bytes = bufferFrom(str, enc);
      var max = length == null || typeof length === 'string' ? bytes.length : Math.min(length | 0, bytes.length);
      for (var i = 0; i < max && off + i < arr.length; i++) arr[off + i] = bytes[i];
      return max;
    };
    return arr;
  }
  function bufferFrom(data, format) {
    var enc = String(format || 'utf8').toLowerCase().replace(/-/g, '');
    if (typeof data === 'string') {
      if (enc === 'base64') return makeBuffer(b64ToBytes(data));
      if (enc === 'hex') return makeBuffer(hexToBytes(data));
      if (enc === 'latin1' || enc === 'binary' || enc === 'ascii') {
        var latin = [];
        for (var i = 0; i < data.length; i++) latin.push(data.charCodeAt(i) & 255);
        return makeBuffer(latin);
      }
      return makeBuffer(utf8Encode(data));
    }
    return makeBuffer(toBytes(data));
  }
  function bufferToString(buf, format) {
    return makeBuffer(toBytes(buf)).toString(format || 'utf8');
  }
  globalThis.btoa = function (s) { return bytesToB64(utf8Encode(String(s))); };
  globalThis.atob = function (s) { return utf8Decode(b64ToBytes(String(s))); };

  /* ---------- ES2021+ 常用方法补齐（旧版 QuickJS 可能缺失） ---------- */
  if (!Array.prototype.at) {
    Object.defineProperty(Array.prototype, 'at', { value: function (n) { n = Math.trunc(n) || 0; if (n < 0) n += this.length; return this[n]; }, writable: true, configurable: true });
  }
  if (!String.prototype.at) {
    Object.defineProperty(String.prototype, 'at', { value: function (n) { n = Math.trunc(n) || 0; var s = String(this); if (n < 0) n += s.length; return s.charAt(n); }, writable: true, configurable: true });
  }
  if (!String.prototype.replaceAll) {
    Object.defineProperty(String.prototype, 'replaceAll', {
      value: function (search, replacement) {
        var s = String(this);
        if (search instanceof RegExp) {
          if (!search.global) throw new TypeError('replaceAll must be called with a global RegExp');
          return s.replace(search, replacement);
        }
        var needle = String(search);
        if (!needle) return s;
        var out = '', i = 0;
        while (true) {
          var idx = s.indexOf(needle, i);
          if (idx < 0) { out += s.slice(i); break; }
          out += s.slice(i, idx);
          out += typeof replacement === 'function' ? replacement(needle, idx, s) : String(replacement);
          i = idx + needle.length;
        }
        return out;
      },
      writable: true,
      configurable: true
    });
  }
  if (!Object.hasOwn) {
    Object.hasOwn = function (obj, key) { return Object.prototype.hasOwnProperty.call(obj, key); };
  }
  if (!Array.prototype.findLast) {
    Object.defineProperty(Array.prototype, 'findLast', { value: function (fn, thisArg) { for (var i = this.length - 1; i >= 0; i--) if (fn.call(thisArg, this[i], i, this)) return this[i]; return undefined; }, writable: true, configurable: true });
  }
  if (!Array.prototype.findLastIndex) {
    Object.defineProperty(Array.prototype, 'findLastIndex', { value: function (fn, thisArg) { for (var i = this.length - 1; i >= 0; i--) if (fn.call(thisArg, this[i], i, this)) return i; return -1; }, writable: true, configurable: true });
  }
  if (!Promise.allSettled) {
    Promise.allSettled = function (list) {
      return Promise.all(Array.prototype.map.call(list, function (p) {
        return Promise.resolve(p).then(
          function (value) { return { status: 'fulfilled', value: value }; },
          function (reason) { return { status: 'rejected', reason: reason }; }
        );
      }));
    };
  }
  if (!Promise.any) {
    Promise.any = function (list) {
      return new Promise(function (resolve, reject) {
        var items = Array.prototype.slice.call(list);
        if (!items.length) { reject(new Error('All promises were rejected')); return; }
        var left = items.length, errors = [];
        items.forEach(function (p, i) {
          Promise.resolve(p).then(resolve, function (err) {
            errors[i] = err;
            left--;
            if (left === 0) reject(new Error('All promises were rejected'));
          });
        });
      });
    };
  }
  if (!globalThis.queueMicrotask) {
    globalThis.queueMicrotask = function (fn) { Promise.resolve().then(fn); };
  }
  if (!globalThis.performance || typeof globalThis.performance.now !== 'function') {
    globalThis.performance = { now: function () { return Date.now(); } };
  }
  if (!globalThis.structuredClone) {
    globalThis.structuredClone = function (value) { try { return JSON.parse(JSON.stringify(value)); } catch (e) { return value; } };
  }
  if (!globalThis.Buffer) {
    globalThis.Buffer = {
      from: function (value, encoding) { return bufferFrom(value, encoding); },
      alloc: function (size, fill) {
        var len = Math.max(0, size | 0);
        var arr = makeBuffer(new Array(len));
        if (typeof fill === 'number') { for (var i = 0; i < len; i++) arr[i] = fill & 255; }
        else if (typeof fill === 'string' && fill.length) {
          var bytes = bufferFrom(fill, 'utf8');
          for (var j = 0; j < len; j++) arr[j] = bytes[j % bytes.length];
        }
        return arr;
      },
      allocUnsafe: function (size) { return makeBuffer(new Array(Math.max(0, size | 0))); },
      isBuffer: function (obj) { return !!(obj && obj._isBuffer === true); },
      byteLength: function (value, encoding) { return bufferFrom(value, encoding).length; },
      isEncoding: function (enc) { var e = String(enc || '').toLowerCase(); return ['utf8', 'utf-8', 'base64', 'hex', 'latin1', 'binary', 'ascii'].indexOf(e) >= 0; },
      concat: function (list, totalLength) {
        var out = [], i, j;
        for (i = 0; i < list.length; i++) {
          var bytes = toBytes(list[i]);
          for (j = 0; j < bytes.length; j++) out.push(bytes[j]);
        }
        if (totalLength != null) {
          if (out.length > totalLength) out = out.slice(0, totalLength);
          else while (out.length < totalLength) out.push(0);
        }
        return makeBuffer(out);
      }
    };
  }
  if (!globalThis.TextEncoder) {
    globalThis.TextEncoder = function () { this.encoding = 'utf-8'; };
    globalThis.TextEncoder.prototype.encode = function (str) { return new Uint8Array(utf8Encode(str)); };
  }
  if (!globalThis.TextDecoder) {
    globalThis.TextDecoder = function () { this.encoding = 'utf-8'; };
    globalThis.TextDecoder.prototype.decode = function (bytes) { return bytes ? utf8Decode(toBytes(bytes)) : ''; };
  }
  if (!globalThis.crypto) globalThis.crypto = {};
  if (typeof globalThis.crypto.getRandomValues !== 'function') {
    globalThis.crypto.getRandomValues = function (arr) {
      var size = arr && typeof arr.length === 'number' ? arr.length : 0;
      if (!size) return arr;
      var bytes = b64ToBytes(globalThis.__host_random_bytes(size));
      for (var i = 0; i < size; i++) arr[i] = bytes[i] || 0;
      return arr;
    };
  }
  function decodePart(s) { try { return decodeURIComponent(String(s).replace(/\+/g, ' ')); } catch (e) { return String(s); } }
  function URLSearchParamsPoly(init) {
    this._pairs = [];
    if (init == null) return;
    if (typeof init === 'string') {
      var s = init.charAt(0) === '?' ? init.slice(1) : init;
      if (!s) return;
      var parts = s.split('&');
      for (var i = 0; i < parts.length; i++) {
        if (!parts[i]) continue;
        var eq = parts[i].indexOf('=');
        var k = eq >= 0 ? parts[i].slice(0, eq) : parts[i];
        var v = eq >= 0 ? parts[i].slice(eq + 1) : '';
        this._pairs.push([decodePart(k), decodePart(v)]);
      }
    } else if (init && init._pairs) {
      for (var j = 0; j < init._pairs.length; j++) this._pairs.push([init._pairs[j][0], init._pairs[j][1]]);
    } else if (typeof init === 'object') {
      for (var key in init) {
        if (Object.prototype.hasOwnProperty.call(init, key)) this._pairs.push([String(key), String(init[key])]);
      }
    }
  }
  URLSearchParamsPoly.prototype.append = function (name, value) { this._pairs.push([String(name), String(value)]); };
  URLSearchParamsPoly.prototype.delete = function (name) {
    var n = String(name), out = [];
    for (var i = 0; i < this._pairs.length; i++) if (this._pairs[i][0] !== n) out.push(this._pairs[i]);
    this._pairs = out;
  };
  URLSearchParamsPoly.prototype.get = function (name) {
    var n = String(name);
    for (var i = 0; i < this._pairs.length; i++) if (this._pairs[i][0] === n) return this._pairs[i][1];
    return null;
  };
  URLSearchParamsPoly.prototype.getAll = function (name) {
    var n = String(name), out = [];
    for (var i = 0; i < this._pairs.length; i++) if (this._pairs[i][0] === n) out.push(this._pairs[i][1]);
    return out;
  };
  URLSearchParamsPoly.prototype.has = function (name) {
    var n = String(name);
    for (var i = 0; i < this._pairs.length; i++) if (this._pairs[i][0] === n) return true;
    return false;
  };
  URLSearchParamsPoly.prototype.set = function (name, value) {
    var n = String(name), found = false, out = [];
    for (var i = 0; i < this._pairs.length; i++) {
      if (this._pairs[i][0] === n) {
        if (!found) { out.push([n, String(value)]); found = true; }
      } else out.push(this._pairs[i]);
    }
    if (!found) out.push([n, String(value)]);
    this._pairs = out;
  };
  URLSearchParamsPoly.prototype.sort = function () {
    this._pairs.sort(function (a, b) { return a[0] < b[0] ? -1 : (a[0] > b[0] ? 1 : 0); });
  };
  URLSearchParamsPoly.prototype.toString = function () {
    var out = [];
    for (var i = 0; i < this._pairs.length; i++) {
      var k = encodeURIComponent(this._pairs[i][0]).replace(/%20/g, '+');
      var v = encodeURIComponent(this._pairs[i][1]).replace(/%20/g, '+');
      out.push(k + '=' + v);
    }
    return out.join('&');
  };
  URLSearchParamsPoly.prototype.forEach = function (fn, thisArg) {
    for (var i = 0; i < this._pairs.length; i++) fn.call(thisArg, this._pairs[i][1], this._pairs[i][0], this);
  };
  URLSearchParamsPoly.prototype.keys = function () {
    var list = [];
    for (var i = 0; i < this._pairs.length; i++) list.push(this._pairs[i][0]);
    return list[Symbol.iterator] ? list[Symbol.iterator]() : list;
  };
  URLSearchParamsPoly.prototype.values = function () {
    var list = [];
    for (var i = 0; i < this._pairs.length; i++) list.push(this._pairs[i][1]);
    return list[Symbol.iterator] ? list[Symbol.iterator]() : list;
  };
  URLSearchParamsPoly.prototype.entries = function () {
    var list = [];
    for (var i = 0; i < this._pairs.length; i++) list.push([this._pairs[i][0], this._pairs[i][1]]);
    return list[Symbol.iterator] ? list[Symbol.iterator]() : list;
  };
  if (!globalThis.URLSearchParams) globalThis.URLSearchParams = URLSearchParamsPoly;
  if (!globalThis.URL) {
    globalThis.URL = function (input, base) {
      if (!(this instanceof globalThis.URL)) throw new TypeError('Failed to construct URL');
      var raw = String(input);
      var re = /^([a-zA-Z][a-zA-Z0-9+.-]*):\/\/([^\/?#]*)([^?#]*)(\?[^#]*)?(#.*)?/;
      var m = re.exec(raw);
      if (!m && base) {
        var b = (base instanceof globalThis.URL) ? base : new globalThis.URL(base);
        if (raw.slice(0, 2) === '//') raw = b.protocol + raw;
        else if (raw.charAt(0) === '/') raw = b.protocol + '//' + b.host + raw;
        else if (raw.charAt(0) === '?') raw = b.protocol + '//' + b.host + b.pathname + raw;
        else if (raw.charAt(0) === '#') raw = b.href.split('#')[0] + raw;
        else raw = b.protocol + '//' + b.host + b.pathname.slice(0, b.pathname.lastIndexOf('/') + 1) + raw;
        m = re.exec(raw);
      }
      if (!m) throw new TypeError('Invalid URL: ' + input);
      var authority = m[2] || '';
      var at = authority.lastIndexOf('@');
      var userinfo = at >= 0 ? authority.slice(0, at) : '';
      var hostport = at >= 0 ? authority.slice(at + 1) : authority;
      var colonIdx = hostport.lastIndexOf(':');
      var hostname = hostport, port = '';
      if (colonIdx >= 0 && hostport.indexOf(']') < colonIdx) {
        hostname = hostport.slice(0, colonIdx);
        port = hostport.slice(colonIdx + 1);
      }
      var userColon = userinfo.indexOf(':');
      this.protocol = m[1].toLowerCase() + ':';
      this.username = userColon >= 0 ? userinfo.slice(0, userColon) : userinfo;
      this.password = userColon >= 0 ? userinfo.slice(userColon + 1) : '';
      this.host = hostport;
      this.hostname = hostname;
      this.port = port;
      this.pathname = m[3] || '/';
      this.search = m[4] || '';
      this.hash = m[5] || '';
      this.origin = this.protocol + '//' + hostport;
      this.href = this.protocol + '//' + authority + this.pathname + this.search + this.hash;
      var self = this;
      var sp = new URLSearchParamsPoly(this.search);
      var mutators = ['append', 'delete', 'set', 'sort'];
      for (var mi = 0; mi < mutators.length; mi++) {
        (function (method) {
          var orig = sp[method];
          sp[method] = function () {
            var ret = orig.apply(sp, arguments);
            var qs = sp.toString();
            self.search = qs ? '?' + qs : '';
            self.href = self.protocol + '//' + authority + self.pathname + self.search + self.hash;
            return ret;
          };
        })(mutators[mi]);
      }
      this.searchParams = sp;
      this.toString = function () { return this.href; };
      this.toJSON = function () { return this.href; };
    };
  }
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
    try { callback(null, resp, resp.body); } catch (e) { hostLog('error', 'request callback error: ' + (e && e.stack || e)); }
  }

  var pendingRequests = 0;
  function scheduleTask(fn, delay, repeat) {
    var id = timerSeq++;
    timers.push({ id: id, at: Date.now() + (parseInt(delay, 10) || 0), fn: fn, delay: parseInt(delay, 10) || 0, repeat: !!repeat });
    return id;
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
    var cb = typeof callback === 'function' ? callback : function () {};
    pendingRequests++;
    scheduleTask(function () {
      try { doRequest(url, options, cb); } finally { pendingRequests = Math.max(0, pendingRequests - 1); }
    }, 0);
    return function () {};
  };
  lx.utils = lx.utils || {};
  lx.utils.crypto = lx.utils.crypto || {};
  function cryptoCall(name, payload) {
    var fn = globalThis[name];
    if (typeof fn !== 'function') throw new Error('LX 运行时缺少加密桥接');
    var raw = fn(JSON.stringify(payload));
    var res;
    try { res = JSON.parse(String(raw)); } catch (e) { throw new Error('加密结果解析失败'); }
    if (!res || !res.ok) throw new Error((res && res.error) || '加密失败');
    return makeBuffer(b64ToBytes(res.data));
  }
  lx.utils.crypto.md5 = function (str) { return globalThis.__host_md5(String(str)); };
  lx.utils.crypto.randomBytes = function (size) {
    var bytes = b64ToBytes(globalThis.__host_random_bytes(size | 0));
    return typeof Uint8Array !== 'undefined' ? makeBuffer(bytes) : bytes;
  };
  lx.utils.crypto.aesEncrypt = function (buffer, mode, key, iv) {
    return cryptoCall('__host_aes', {
      data: bytesToB64(toBytes(buffer)),
      mode: String(mode || 'aes-128-cbc'),
      key: bytesToB64(toBytes(key)),
      iv: iv == null ? '' : bytesToB64(toBytes(iv))
    });
  };
  lx.utils.crypto.rsaEncrypt = function (buffer, key) {
    var keyText = typeof key === 'string' ? key : utf8Decode(toBytes(key));
    return cryptoCall('__host_rsa', { data: bytesToB64(toBytes(buffer)), key: keyText });
  };
  lx.utils.buffer = lx.utils.buffer || {};
  lx.utils.buffer.from = function (data, format) { return bufferFrom(data, format); };
  lx.utils.buffer.bufToString = function (buf, format) { return bufferToString(buf, format); };
  globalThis.lx = lx;

  globalThis.setTimeout = function (fn, delay) { return scheduleTask(fn, delay, false); };
  globalThis.setInterval = function (fn, delay) { return scheduleTask(fn, Math.max(16, parseInt(delay, 10) || 0), true); };
  globalThis.clearInterval = globalThis.clearTimeout = function (id) {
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
    pending: function () {
      var n = pendingRequests;
      for (var i = 0; i < timers.length; i++) {
        var t = timers[i];
        if (!t.repeat && (t.at - Date.now()) <= 3000) n++;
      }
      return n;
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
              var task = due[j];
              var fn = task.fn;
              if (task.repeat) {
                task.at = Date.now() + Math.max(16, task.delay || 16);
                timers.push(task);
              }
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
