"use strict";
var ExileCore = (() => {
  var __create = Object.create;
  var __defProp = Object.defineProperty;
  var __getOwnPropDesc = Object.getOwnPropertyDescriptor;
  var __getOwnPropNames = Object.getOwnPropertyNames;
  var __getProtoOf = Object.getPrototypeOf, __hasOwnProp = Object.prototype.hasOwnProperty;
  var __require = /* @__PURE__ */ ((x) => typeof require < "u" ? require : typeof Proxy < "u" ? new Proxy(x, {
    get: (a, b) => (typeof require < "u" ? require : a)[b]
  }) : x)(function(x) {
    if (typeof require < "u") return require.apply(this, arguments);
    throw Error('Dynamic require of "' + x + '" is not supported');
  });
  var __commonJS = (cb, mod) => function() {
    try {
      return mod || (0, cb[__getOwnPropNames(cb)[0]])((mod = { exports: {} }).exports, mod), mod.exports;
    } catch (e) {
      throw mod = 0, e;
    }
  };
  var __export = (target, all) => {
    for (var name in all)
      __defProp(target, name, { get: all[name], enumerable: !0 });
  }, __copyProps = (to, from, except, desc) => {
    if (from && typeof from == "object" || typeof from == "function")
      for (let key of __getOwnPropNames(from))
        !__hasOwnProp.call(to, key) && key !== except && __defProp(to, key, { get: () => from[key], enumerable: !(desc = __getOwnPropDesc(from, key)) || desc.enumerable });
    return to;
  };
  var __toESM = (mod, isNodeMode, target) => (target = mod != null ? __create(__getProtoOf(mod)) : {}, __copyProps(
    // If the importer is in node compatibility mode or this is not an ESM
    // file that has been converted to a CommonJS file using a Babel-
    // compatible transform (i.e. "__esModule" has not been set), then set
    // "default" to the CommonJS "module.exports" for node compatibility.
    isNodeMode || !mod || !mod.__esModule ? __defProp(target, "default", { value: mod, enumerable: !0 }) : target,
    mod
  )), __toCommonJS = (mod) => __copyProps(__defProp({}, "__esModule", { value: !0 }), mod);

  // node_modules/object-hash/dist/object_hash.js
  var require_object_hash = __commonJS({
    "node_modules/object-hash/dist/object_hash.js"(exports, module) {
      "use strict";
      (function(e) {
        var t2;
        typeof exports == "object" ? module.exports = e() : typeof define == "function" && define.amd ? define(e) : (typeof window < "u" ? t2 = window : typeof global < "u" ? t2 = global : typeof self < "u" && (t2 = self), t2.objectHash = e());
      })(function() {
        return (function r(o, i, u) {
          function s2(n2, e2) {
            if (!i[n2]) {
              if (!o[n2]) {
                var t2 = typeof __require == "function" && __require;
                if (!e2 && t2) return t2(n2, !0);
                if (a) return a(n2, !0);
                throw new Error("Cannot find module '" + n2 + "'");
              }
              e2 = i[n2] = { exports: {} }, o[n2][0].call(e2.exports, function(e3) {
                var t3 = o[n2][1][e3];
                return s2(t3 || e3);
              }, e2, e2.exports, r, o, i, u);
            }
            return i[n2].exports;
          }
          for (var a = typeof __require == "function" && __require, e = 0; e < u.length; e++) s2(u[e]);
          return s2;
        })({ 1: [function(w, b, m) {
          (function(e, n2, s2, c, d, h, p, g, y) {
            "use strict";
            var r = w("crypto");
            function t2(e2, t3) {
              t3 = u(e2, t3);
              var n3;
              return (n3 = t3.algorithm !== "passthrough" ? r.createHash(t3.algorithm) : new l2()).write === void 0 && (n3.write = n3.update, n3.end = n3.update), f(t3, n3).dispatch(e2), n3.update || n3.end(""), n3.digest ? n3.digest(t3.encoding === "buffer" ? void 0 : t3.encoding) : (e2 = n3.read(), t3.encoding !== "buffer" ? e2.toString(t3.encoding) : e2);
            }
            (m = b.exports = t2).sha1 = function(e2) {
              return t2(e2);
            }, m.keys = function(e2) {
              return t2(e2, { excludeValues: !0, algorithm: "sha1", encoding: "hex" });
            }, m.MD5 = function(e2) {
              return t2(e2, { algorithm: "md5", encoding: "hex" });
            }, m.keysMD5 = function(e2) {
              return t2(e2, { algorithm: "md5", encoding: "hex", excludeValues: !0 });
            };
            var o = r.getHashes ? r.getHashes().slice() : ["sha1", "md5"], i = (o.push("passthrough"), ["buffer", "hex", "binary", "base64"]);
            function u(e2, t3) {
              var n3 = {};
              if (n3.algorithm = (t3 = t3 || {}).algorithm || "sha1", n3.encoding = t3.encoding || "hex", n3.excludeValues = !!t3.excludeValues, n3.algorithm = n3.algorithm.toLowerCase(), n3.encoding = n3.encoding.toLowerCase(), n3.ignoreUnknown = t3.ignoreUnknown === !0, n3.respectType = t3.respectType !== !1, n3.respectFunctionNames = t3.respectFunctionNames !== !1, n3.respectFunctionProperties = t3.respectFunctionProperties !== !1, n3.unorderedArrays = t3.unorderedArrays === !0, n3.unorderedSets = t3.unorderedSets !== !1, n3.unorderedObjects = t3.unorderedObjects !== !1, n3.replacer = t3.replacer || void 0, n3.excludeKeys = t3.excludeKeys || void 0, e2 === void 0) throw new Error("Object argument required.");
              for (var r2 = 0; r2 < o.length; ++r2) o[r2].toLowerCase() === n3.algorithm.toLowerCase() && (n3.algorithm = o[r2]);
              if (o.indexOf(n3.algorithm) === -1) throw new Error('Algorithm "' + n3.algorithm + '"  not supported. supported values: ' + o.join(", "));
              if (i.indexOf(n3.encoding) === -1 && n3.algorithm !== "passthrough") throw new Error('Encoding "' + n3.encoding + '"  not supported. supported values: ' + i.join(", "));
              return n3;
            }
            function a(e2) {
              if (typeof e2 == "function") return /^function\s+\w*\s*\(\s*\)\s*{\s+\[native code\]\s+}$/i.exec(Function.prototype.toString.call(e2)) != null;
            }
            function f(o2, t3, i2) {
              i2 = i2 || [];
              function u2(e2) {
                return t3.update ? t3.update(e2, "utf8") : t3.write(e2, "utf8");
              }
              return { dispatch: function(e2) {
                return this["_" + ((e2 = o2.replacer ? o2.replacer(e2) : e2) === null ? "null" : typeof e2)](e2);
              }, _object: function(t4) {
                var n3, e2 = Object.prototype.toString.call(t4), r2 = /\[object (.*)\]/i.exec(e2);
                if (r2 = (r2 = r2 ? r2[1] : "unknown:[" + e2 + "]").toLowerCase(), 0 <= (e2 = i2.indexOf(t4))) return this.dispatch("[CIRCULAR:" + e2 + "]");
                if (i2.push(t4), s2 !== void 0 && s2.isBuffer && s2.isBuffer(t4)) return u2("buffer:"), u2(t4);
                if (r2 === "object" || r2 === "function" || r2 === "asyncfunction") return e2 = Object.keys(t4), o2.unorderedObjects && (e2 = e2.sort()), o2.respectType === !1 || a(t4) || e2.splice(0, 0, "prototype", "__proto__", "constructor"), o2.excludeKeys && (e2 = e2.filter(function(e3) {
                  return !o2.excludeKeys(e3);
                })), u2("object:" + e2.length + ":"), n3 = this, e2.forEach(function(e3) {
                  n3.dispatch(e3), u2(":"), o2.excludeValues || n3.dispatch(t4[e3]), u2(",");
                });
                if (!this["_" + r2]) {
                  if (o2.ignoreUnknown) return u2("[" + r2 + "]");
                  throw new Error('Unknown object type "' + r2 + '"');
                }
                this["_" + r2](t4);
              }, _array: function(e2, t4) {
                t4 = t4 !== void 0 ? t4 : o2.unorderedArrays !== !1;
                var n3 = this;
                if (u2("array:" + e2.length + ":"), !t4 || e2.length <= 1) return e2.forEach(function(e3) {
                  return n3.dispatch(e3);
                });
                var r2 = [], t4 = e2.map(function(e3) {
                  var t5 = new l2(), n4 = i2.slice();
                  return f(o2, t5, n4).dispatch(e3), r2 = r2.concat(n4.slice(i2.length)), t5.read().toString();
                });
                return i2 = i2.concat(r2), t4.sort(), this._array(t4, !1);
              }, _date: function(e2) {
                return u2("date:" + e2.toJSON());
              }, _symbol: function(e2) {
                return u2("symbol:" + e2.toString());
              }, _error: function(e2) {
                return u2("error:" + e2.toString());
              }, _boolean: function(e2) {
                return u2("bool:" + e2.toString());
              }, _string: function(e2) {
                u2("string:" + e2.length + ":"), u2(e2.toString());
              }, _function: function(e2) {
                u2("fn:"), a(e2) ? this.dispatch("[native]") : this.dispatch(e2.toString()), o2.respectFunctionNames !== !1 && this.dispatch("function-name:" + String(e2.name)), o2.respectFunctionProperties && this._object(e2);
              }, _number: function(e2) {
                return u2("number:" + e2.toString());
              }, _xml: function(e2) {
                return u2("xml:" + e2.toString());
              }, _null: function() {
                return u2("Null");
              }, _undefined: function() {
                return u2("Undefined");
              }, _regexp: function(e2) {
                return u2("regex:" + e2.toString());
              }, _uint8array: function(e2) {
                return u2("uint8array:"), this.dispatch(Array.prototype.slice.call(e2));
              }, _uint8clampedarray: function(e2) {
                return u2("uint8clampedarray:"), this.dispatch(Array.prototype.slice.call(e2));
              }, _int8array: function(e2) {
                return u2("int8array:"), this.dispatch(Array.prototype.slice.call(e2));
              }, _uint16array: function(e2) {
                return u2("uint16array:"), this.dispatch(Array.prototype.slice.call(e2));
              }, _int16array: function(e2) {
                return u2("int16array:"), this.dispatch(Array.prototype.slice.call(e2));
              }, _uint32array: function(e2) {
                return u2("uint32array:"), this.dispatch(Array.prototype.slice.call(e2));
              }, _int32array: function(e2) {
                return u2("int32array:"), this.dispatch(Array.prototype.slice.call(e2));
              }, _float32array: function(e2) {
                return u2("float32array:"), this.dispatch(Array.prototype.slice.call(e2));
              }, _float64array: function(e2) {
                return u2("float64array:"), this.dispatch(Array.prototype.slice.call(e2));
              }, _arraybuffer: function(e2) {
                return u2("arraybuffer:"), this.dispatch(new Uint8Array(e2));
              }, _url: function(e2) {
                return u2("url:" + e2.toString());
              }, _map: function(e2) {
                return u2("map:"), e2 = Array.from(e2), this._array(e2, o2.unorderedSets !== !1);
              }, _set: function(e2) {
                return u2("set:"), e2 = Array.from(e2), this._array(e2, o2.unorderedSets !== !1);
              }, _file: function(e2) {
                return u2("file:"), this.dispatch([e2.name, e2.size, e2.type, e2.lastModfied]);
              }, _blob: function() {
                if (o2.ignoreUnknown) return u2("[blob]");
                throw Error(`Hashing Blob objects is currently not supported
(see https://github.com/puleos/object-hash/issues/26)
Use "options.replacer" or "options.ignoreUnknown"
`);
              }, _domwindow: function() {
                return u2("domwindow");
              }, _bigint: function(e2) {
                return u2("bigint:" + e2.toString());
              }, _process: function() {
                return u2("process");
              }, _timer: function() {
                return u2("timer");
              }, _pipe: function() {
                return u2("pipe");
              }, _tcp: function() {
                return u2("tcp");
              }, _udp: function() {
                return u2("udp");
              }, _tty: function() {
                return u2("tty");
              }, _statwatcher: function() {
                return u2("statwatcher");
              }, _securecontext: function() {
                return u2("securecontext");
              }, _connection: function() {
                return u2("connection");
              }, _zlib: function() {
                return u2("zlib");
              }, _context: function() {
                return u2("context");
              }, _nodescript: function() {
                return u2("nodescript");
              }, _httpparser: function() {
                return u2("httpparser");
              }, _dataview: function() {
                return u2("dataview");
              }, _signal: function() {
                return u2("signal");
              }, _fsevent: function() {
                return u2("fsevent");
              }, _tlswrap: function() {
                return u2("tlswrap");
              } };
            }
            function l2() {
              return { buf: "", write: function(e2) {
                this.buf += e2;
              }, end: function(e2) {
                this.buf += e2;
              }, read: function() {
                return this.buf;
              } };
            }
            m.writeToStream = function(e2, t3, n3) {
              return n3 === void 0 && (n3 = t3, t3 = {}), f(t3 = u(e2, t3), n3).dispatch(e2);
            };
          }).call(this, w("lYpoI2"), typeof self < "u" ? self : typeof window < "u" ? window : {}, w("buffer").Buffer, arguments[3], arguments[4], arguments[5], arguments[6], "/fake_9a5aa49d.js", "/");
        }, { buffer: 3, crypto: 5, lYpoI2: 11 }], 2: [function(e, t2, f) {
          (function(e2, t3, n2, r, o, i, u, s2, a) {
            (function(e3) {
              "use strict";
              var a2 = typeof Uint8Array < "u" ? Uint8Array : Array, t4 = 43, n3 = 47, r2 = 48, o2 = 97, i2 = 65, u2 = 45, s3 = 95;
              function f2(e4) {
                return e4 = e4.charCodeAt(0), e4 === t4 || e4 === u2 ? 62 : e4 === n3 || e4 === s3 ? 63 : e4 < r2 ? -1 : e4 < r2 + 10 ? e4 - r2 + 26 + 26 : e4 < i2 + 26 ? e4 - i2 : e4 < o2 + 26 ? e4 - o2 + 26 : void 0;
              }
              e3.toByteArray = function(e4) {
                var t5, n4;
                if (0 < e4.length % 4) throw new Error("Invalid string. Length must be a multiple of 4");
                var r3 = e4.length, r3 = e4.charAt(r3 - 2) === "=" ? 2 : e4.charAt(r3 - 1) === "=" ? 1 : 0, o3 = new a2(3 * e4.length / 4 - r3), i3 = 0 < r3 ? e4.length - 4 : e4.length, u3 = 0;
                function s4(e5) {
                  o3[u3++] = e5;
                }
                for (t5 = 0; t5 < i3; t5 += 4, 0) s4((16711680 & (n4 = f2(e4.charAt(t5)) << 18 | f2(e4.charAt(t5 + 1)) << 12 | f2(e4.charAt(t5 + 2)) << 6 | f2(e4.charAt(t5 + 3)))) >> 16), s4((65280 & n4) >> 8), s4(255 & n4);
                return r3 == 2 ? s4(255 & (n4 = f2(e4.charAt(t5)) << 2 | f2(e4.charAt(t5 + 1)) >> 4)) : r3 == 1 && (s4((n4 = f2(e4.charAt(t5)) << 10 | f2(e4.charAt(t5 + 1)) << 4 | f2(e4.charAt(t5 + 2)) >> 2) >> 8 & 255), s4(255 & n4)), o3;
              }, e3.fromByteArray = function(e4) {
                var t5, n4, r3, o3, i3 = e4.length % 3, u3 = "";
                function s4(e5) {
                  return "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".charAt(e5);
                }
                for (t5 = 0, r3 = e4.length - i3; t5 < r3; t5 += 3) n4 = (e4[t5] << 16) + (e4[t5 + 1] << 8) + e4[t5 + 2], u3 += s4((o3 = n4) >> 18 & 63) + s4(o3 >> 12 & 63) + s4(o3 >> 6 & 63) + s4(63 & o3);
                switch (i3) {
                  case 1:
                    u3 = (u3 += s4((n4 = e4[e4.length - 1]) >> 2)) + s4(n4 << 4 & 63) + "==";
                    break;
                  case 2:
                    u3 = (u3 = (u3 += s4((n4 = (e4[e4.length - 2] << 8) + e4[e4.length - 1]) >> 10)) + s4(n4 >> 4 & 63)) + s4(n4 << 2 & 63) + "=";
                }
                return u3;
              };
            })(f === void 0 ? this.base64js = {} : f);
          }).call(this, e("lYpoI2"), typeof self < "u" ? self : typeof window < "u" ? window : {}, e("buffer").Buffer, arguments[3], arguments[4], arguments[5], arguments[6], "/node_modules/gulp-browserify/node_modules/base64-js/lib/b64.js", "/node_modules/gulp-browserify/node_modules/base64-js/lib");
        }, { buffer: 3, lYpoI2: 11 }], 3: [function(O, e, H) {
          (function(e2, n2, f, r, h, p, g, y, w) {
            var a = O("base64-js"), i = O("ieee754");
            function f(e3, t3, n3) {
              if (!(this instanceof f)) return new f(e3, t3, n3);
              var r2, o2, i2, u2, s3 = typeof e3;
              if (t3 === "base64" && s3 == "string") for (e3 = (u2 = e3).trim ? u2.trim() : u2.replace(/^\s+|\s+$/g, ""); e3.length % 4 != 0; ) e3 += "=";
              if (s3 == "number") r2 = j(e3);
              else if (s3 == "string") r2 = f.byteLength(e3, t3);
              else {
                if (s3 != "object") throw new Error("First argument needs to be a number, array or string.");
                r2 = j(e3.length);
              }
              if (f._useTypedArrays ? o2 = f._augment(new Uint8Array(r2)) : ((o2 = this).length = r2, o2._isBuffer = !0), f._useTypedArrays && typeof e3.byteLength == "number") o2._set(e3);
              else if (C(u2 = e3) || f.isBuffer(u2) || u2 && typeof u2 == "object" && typeof u2.length == "number") for (i2 = 0; i2 < r2; i2++) f.isBuffer(e3) ? o2[i2] = e3.readUInt8(i2) : o2[i2] = e3[i2];
              else if (s3 == "string") o2.write(e3, 0, t3);
              else if (s3 == "number" && !f._useTypedArrays && !n3) for (i2 = 0; i2 < r2; i2++) o2[i2] = 0;
              return o2;
            }
            function b(e3, t3, n3, r2) {
              return f._charsWritten = c((function(e4) {
                for (var t4 = [], n4 = 0; n4 < e4.length; n4++) t4.push(255 & e4.charCodeAt(n4));
                return t4;
              })(t3), e3, n3, r2);
            }
            function m(e3, t3, n3, r2) {
              return f._charsWritten = c((function(e4) {
                for (var t4, n4, r3 = [], o2 = 0; o2 < e4.length; o2++) n4 = e4.charCodeAt(o2), t4 = n4 >> 8, n4 = n4 % 256, r3.push(n4), r3.push(t4);
                return r3;
              })(t3), e3, n3, r2);
            }
            function v(e3, t3, n3) {
              var r2 = "";
              n3 = Math.min(e3.length, n3);
              for (var o2 = t3; o2 < n3; o2++) r2 += String.fromCharCode(e3[o2]);
              return r2;
            }
            function o(e3, t3, n3, r2) {
              r2 || (d(typeof n3 == "boolean", "missing or invalid endian"), d(t3 != null, "missing offset"), d(t3 + 1 < e3.length, "Trying to read beyond buffer length"));
              var o2, r2 = e3.length;
              if (!(r2 <= t3)) return n3 ? (o2 = e3[t3], t3 + 1 < r2 && (o2 |= e3[t3 + 1] << 8)) : (o2 = e3[t3] << 8, t3 + 1 < r2 && (o2 |= e3[t3 + 1])), o2;
            }
            function u(e3, t3, n3, r2) {
              r2 || (d(typeof n3 == "boolean", "missing or invalid endian"), d(t3 != null, "missing offset"), d(t3 + 3 < e3.length, "Trying to read beyond buffer length"));
              var o2, r2 = e3.length;
              if (!(r2 <= t3)) return n3 ? (t3 + 2 < r2 && (o2 = e3[t3 + 2] << 16), t3 + 1 < r2 && (o2 |= e3[t3 + 1] << 8), o2 |= e3[t3], t3 + 3 < r2 && (o2 += e3[t3 + 3] << 24 >>> 0)) : (t3 + 1 < r2 && (o2 = e3[t3 + 1] << 16), t3 + 2 < r2 && (o2 |= e3[t3 + 2] << 8), t3 + 3 < r2 && (o2 |= e3[t3 + 3]), o2 += e3[t3] << 24 >>> 0), o2;
            }
            function _(e3, t3, n3, r2) {
              if (r2 || (d(typeof n3 == "boolean", "missing or invalid endian"), d(t3 != null, "missing offset"), d(t3 + 1 < e3.length, "Trying to read beyond buffer length")), !(e3.length <= t3)) return r2 = o(e3, t3, n3, !0), 32768 & r2 ? -1 * (65535 - r2 + 1) : r2;
            }
            function E(e3, t3, n3, r2) {
              if (r2 || (d(typeof n3 == "boolean", "missing or invalid endian"), d(t3 != null, "missing offset"), d(t3 + 3 < e3.length, "Trying to read beyond buffer length")), !(e3.length <= t3)) return r2 = u(e3, t3, n3, !0), 2147483648 & r2 ? -1 * (4294967295 - r2 + 1) : r2;
            }
            function I(e3, t3, n3, r2) {
              return r2 || (d(typeof n3 == "boolean", "missing or invalid endian"), d(t3 + 3 < e3.length, "Trying to read beyond buffer length")), i.read(e3, t3, n3, 23, 4);
            }
            function A(e3, t3, n3, r2) {
              return r2 || (d(typeof n3 == "boolean", "missing or invalid endian"), d(t3 + 7 < e3.length, "Trying to read beyond buffer length")), i.read(e3, t3, n3, 52, 8);
            }
            function s2(e3, t3, n3, r2, o2) {
              if (o2 || (d(t3 != null, "missing value"), d(typeof r2 == "boolean", "missing or invalid endian"), d(n3 != null, "missing offset"), d(n3 + 1 < e3.length, "trying to write beyond buffer length"), Y(t3, 65535)), o2 = e3.length, !(o2 <= n3)) for (var i2 = 0, u2 = Math.min(o2 - n3, 2); i2 < u2; i2++) e3[n3 + i2] = (t3 & 255 << 8 * (r2 ? i2 : 1 - i2)) >>> 8 * (r2 ? i2 : 1 - i2);
            }
            function l2(e3, t3, n3, r2, o2) {
              if (o2 || (d(t3 != null, "missing value"), d(typeof r2 == "boolean", "missing or invalid endian"), d(n3 != null, "missing offset"), d(n3 + 3 < e3.length, "trying to write beyond buffer length"), Y(t3, 4294967295)), o2 = e3.length, !(o2 <= n3)) for (var i2 = 0, u2 = Math.min(o2 - n3, 4); i2 < u2; i2++) e3[n3 + i2] = t3 >>> 8 * (r2 ? i2 : 3 - i2) & 255;
            }
            function B(e3, t3, n3, r2, o2) {
              o2 || (d(t3 != null, "missing value"), d(typeof r2 == "boolean", "missing or invalid endian"), d(n3 != null, "missing offset"), d(n3 + 1 < e3.length, "Trying to write beyond buffer length"), F(t3, 32767, -32768)), e3.length <= n3 || s2(e3, 0 <= t3 ? t3 : 65535 + t3 + 1, n3, r2, o2);
            }
            function L(e3, t3, n3, r2, o2) {
              o2 || (d(t3 != null, "missing value"), d(typeof r2 == "boolean", "missing or invalid endian"), d(n3 != null, "missing offset"), d(n3 + 3 < e3.length, "Trying to write beyond buffer length"), F(t3, 2147483647, -2147483648)), e3.length <= n3 || l2(e3, 0 <= t3 ? t3 : 4294967295 + t3 + 1, n3, r2, o2);
            }
            function U(e3, t3, n3, r2, o2) {
              o2 || (d(t3 != null, "missing value"), d(typeof r2 == "boolean", "missing or invalid endian"), d(n3 != null, "missing offset"), d(n3 + 3 < e3.length, "Trying to write beyond buffer length"), D(t3, 34028234663852886e22, -34028234663852886e22)), e3.length <= n3 || i.write(e3, t3, n3, r2, 23, 4);
            }
            function x(e3, t3, n3, r2, o2) {
              o2 || (d(t3 != null, "missing value"), d(typeof r2 == "boolean", "missing or invalid endian"), d(n3 != null, "missing offset"), d(n3 + 7 < e3.length, "Trying to write beyond buffer length"), D(t3, 17976931348623157e292, -17976931348623157e292)), e3.length <= n3 || i.write(e3, t3, n3, r2, 52, 8);
            }
            H.Buffer = f, H.SlowBuffer = f, H.INSPECT_MAX_BYTES = 50, f.poolSize = 8192, f._useTypedArrays = (function() {
              try {
                var e3 = new ArrayBuffer(0), t3 = new Uint8Array(e3);
                return t3.foo = function() {
                  return 42;
                }, t3.foo() === 42 && typeof t3.subarray == "function";
              } catch {
                return !1;
              }
            })(), f.isEncoding = function(e3) {
              switch (String(e3).toLowerCase()) {
                case "hex":
                case "utf8":
                case "utf-8":
                case "ascii":
                case "binary":
                case "base64":
                case "raw":
                case "ucs2":
                case "ucs-2":
                case "utf16le":
                case "utf-16le":
                  return !0;
                default:
                  return !1;
              }
            }, f.isBuffer = function(e3) {
              return !(e3 == null || !e3._isBuffer);
            }, f.byteLength = function(e3, t3) {
              var n3;
              switch (e3 += "", t3 || "utf8") {
                case "hex":
                  n3 = e3.length / 2;
                  break;
                case "utf8":
                case "utf-8":
                  n3 = T(e3).length;
                  break;
                case "ascii":
                case "binary":
                case "raw":
                  n3 = e3.length;
                  break;
                case "base64":
                  n3 = M(e3).length;
                  break;
                case "ucs2":
                case "ucs-2":
                case "utf16le":
                case "utf-16le":
                  n3 = 2 * e3.length;
                  break;
                default:
                  throw new Error("Unknown encoding");
              }
              return n3;
            }, f.concat = function(e3, t3) {
              if (d(C(e3), `Usage: Buffer.concat(list, [totalLength])
list should be an Array.`), e3.length === 0) return new f(0);
              if (e3.length === 1) return e3[0];
              if (typeof t3 != "number") for (o2 = t3 = 0; o2 < e3.length; o2++) t3 += e3[o2].length;
              for (var n3 = new f(t3), r2 = 0, o2 = 0; o2 < e3.length; o2++) {
                var i2 = e3[o2];
                i2.copy(n3, r2), r2 += i2.length;
              }
              return n3;
            }, f.prototype.write = function(e3, t3, n3, r2) {
              isFinite(t3) ? isFinite(n3) || (r2 = n3, n3 = void 0) : (a2 = r2, r2 = t3, t3 = n3, n3 = a2), t3 = Number(t3) || 0;
              var o2, i2, u2, s3, a2 = this.length - t3;
              switch ((!n3 || a2 < (n3 = Number(n3))) && (n3 = a2), r2 = String(r2 || "utf8").toLowerCase()) {
                case "hex":
                  o2 = (function(e4, t4, n4, r3) {
                    n4 = Number(n4) || 0;
                    var o3 = e4.length - n4;
                    (!r3 || o3 < (r3 = Number(r3))) && (r3 = o3), d((o3 = t4.length) % 2 == 0, "Invalid hex string"), o3 / 2 < r3 && (r3 = o3 / 2);
                    for (var i3 = 0; i3 < r3; i3++) {
                      var u3 = parseInt(t4.substr(2 * i3, 2), 16);
                      d(!isNaN(u3), "Invalid hex string"), e4[n4 + i3] = u3;
                    }
                    return f._charsWritten = 2 * i3, i3;
                  })(this, e3, t3, n3);
                  break;
                case "utf8":
                case "utf-8":
                  i2 = this, u2 = t3, s3 = n3, o2 = f._charsWritten = c(T(e3), i2, u2, s3);
                  break;
                case "ascii":
                case "binary":
                  o2 = b(this, e3, t3, n3);
                  break;
                case "base64":
                  i2 = this, u2 = t3, s3 = n3, o2 = f._charsWritten = c(M(e3), i2, u2, s3);
                  break;
                case "ucs2":
                case "ucs-2":
                case "utf16le":
                case "utf-16le":
                  o2 = m(this, e3, t3, n3);
                  break;
                default:
                  throw new Error("Unknown encoding");
              }
              return o2;
            }, f.prototype.toString = function(e3, t3, n3) {
              var r2, o2, i2, u2, s3 = this;
              if (e3 = String(e3 || "utf8").toLowerCase(), t3 = Number(t3) || 0, (n3 = n3 !== void 0 ? Number(n3) : s3.length) === t3) return "";
              switch (e3) {
                case "hex":
                  r2 = (function(e4, t4, n4) {
                    var r3 = e4.length;
                    (!t4 || t4 < 0) && (t4 = 0), (!n4 || n4 < 0 || r3 < n4) && (n4 = r3);
                    for (var o3 = "", i3 = t4; i3 < n4; i3++) o3 += k(e4[i3]);
                    return o3;
                  })(s3, t3, n3);
                  break;
                case "utf8":
                case "utf-8":
                  r2 = (function(e4, t4, n4) {
                    var r3 = "", o3 = "";
                    n4 = Math.min(e4.length, n4);
                    for (var i3 = t4; i3 < n4; i3++) e4[i3] <= 127 ? (r3 += N(o3) + String.fromCharCode(e4[i3]), o3 = "") : o3 += "%" + e4[i3].toString(16);
                    return r3 + N(o3);
                  })(s3, t3, n3);
                  break;
                case "ascii":
                case "binary":
                  r2 = v(s3, t3, n3);
                  break;
                case "base64":
                  o2 = s3, u2 = n3, r2 = (i2 = t3) === 0 && u2 === o2.length ? a.fromByteArray(o2) : a.fromByteArray(o2.slice(i2, u2));
                  break;
                case "ucs2":
                case "ucs-2":
                case "utf16le":
                case "utf-16le":
                  r2 = (function(e4, t4, n4) {
                    for (var r3 = e4.slice(t4, n4), o3 = "", i3 = 0; i3 < r3.length; i3 += 2) o3 += String.fromCharCode(r3[i3] + 256 * r3[i3 + 1]);
                    return o3;
                  })(s3, t3, n3);
                  break;
                default:
                  throw new Error("Unknown encoding");
              }
              return r2;
            }, f.prototype.toJSON = function() {
              return { type: "Buffer", data: Array.prototype.slice.call(this._arr || this, 0) };
            }, f.prototype.copy = function(e3, t3, n3, r2) {
              if (t3 = t3 || 0, (r2 = r2 || r2 === 0 ? r2 : this.length) !== (n3 = n3 || 0) && e3.length !== 0 && this.length !== 0) {
                d(n3 <= r2, "sourceEnd < sourceStart"), d(0 <= t3 && t3 < e3.length, "targetStart out of bounds"), d(0 <= n3 && n3 < this.length, "sourceStart out of bounds"), d(0 <= r2 && r2 <= this.length, "sourceEnd out of bounds"), r2 > this.length && (r2 = this.length);
                var o2 = (r2 = e3.length - t3 < r2 - n3 ? e3.length - t3 + n3 : r2) - n3;
                if (o2 < 100 || !f._useTypedArrays) for (var i2 = 0; i2 < o2; i2++) e3[i2 + t3] = this[i2 + n3];
                else e3._set(this.subarray(n3, n3 + o2), t3);
              }
            }, f.prototype.slice = function(e3, t3) {
              var n3 = this.length;
              if (e3 = S(e3, n3, 0), t3 = S(t3, n3, n3), f._useTypedArrays) return f._augment(this.subarray(e3, t3));
              for (var r2 = t3 - e3, o2 = new f(r2, void 0, !0), i2 = 0; i2 < r2; i2++) o2[i2] = this[i2 + e3];
              return o2;
            }, f.prototype.get = function(e3) {
              return console.log(".get() is deprecated. Access using array indexes instead."), this.readUInt8(e3);
            }, f.prototype.set = function(e3, t3) {
              return console.log(".set() is deprecated. Access using array indexes instead."), this.writeUInt8(e3, t3);
            }, f.prototype.readUInt8 = function(e3, t3) {
              if (t3 || (d(e3 != null, "missing offset"), d(e3 < this.length, "Trying to read beyond buffer length")), !(e3 >= this.length)) return this[e3];
            }, f.prototype.readUInt16LE = function(e3, t3) {
              return o(this, e3, !0, t3);
            }, f.prototype.readUInt16BE = function(e3, t3) {
              return o(this, e3, !1, t3);
            }, f.prototype.readUInt32LE = function(e3, t3) {
              return u(this, e3, !0, t3);
            }, f.prototype.readUInt32BE = function(e3, t3) {
              return u(this, e3, !1, t3);
            }, f.prototype.readInt8 = function(e3, t3) {
              if (t3 || (d(e3 != null, "missing offset"), d(e3 < this.length, "Trying to read beyond buffer length")), !(e3 >= this.length)) return 128 & this[e3] ? -1 * (255 - this[e3] + 1) : this[e3];
            }, f.prototype.readInt16LE = function(e3, t3) {
              return _(this, e3, !0, t3);
            }, f.prototype.readInt16BE = function(e3, t3) {
              return _(this, e3, !1, t3);
            }, f.prototype.readInt32LE = function(e3, t3) {
              return E(this, e3, !0, t3);
            }, f.prototype.readInt32BE = function(e3, t3) {
              return E(this, e3, !1, t3);
            }, f.prototype.readFloatLE = function(e3, t3) {
              return I(this, e3, !0, t3);
            }, f.prototype.readFloatBE = function(e3, t3) {
              return I(this, e3, !1, t3);
            }, f.prototype.readDoubleLE = function(e3, t3) {
              return A(this, e3, !0, t3);
            }, f.prototype.readDoubleBE = function(e3, t3) {
              return A(this, e3, !1, t3);
            }, f.prototype.writeUInt8 = function(e3, t3, n3) {
              n3 || (d(e3 != null, "missing value"), d(t3 != null, "missing offset"), d(t3 < this.length, "trying to write beyond buffer length"), Y(e3, 255)), t3 >= this.length || (this[t3] = e3);
            }, f.prototype.writeUInt16LE = function(e3, t3, n3) {
              s2(this, e3, t3, !0, n3);
            }, f.prototype.writeUInt16BE = function(e3, t3, n3) {
              s2(this, e3, t3, !1, n3);
            }, f.prototype.writeUInt32LE = function(e3, t3, n3) {
              l2(this, e3, t3, !0, n3);
            }, f.prototype.writeUInt32BE = function(e3, t3, n3) {
              l2(this, e3, t3, !1, n3);
            }, f.prototype.writeInt8 = function(e3, t3, n3) {
              n3 || (d(e3 != null, "missing value"), d(t3 != null, "missing offset"), d(t3 < this.length, "Trying to write beyond buffer length"), F(e3, 127, -128)), t3 >= this.length || (0 <= e3 ? this.writeUInt8(e3, t3, n3) : this.writeUInt8(255 + e3 + 1, t3, n3));
            }, f.prototype.writeInt16LE = function(e3, t3, n3) {
              B(this, e3, t3, !0, n3);
            }, f.prototype.writeInt16BE = function(e3, t3, n3) {
              B(this, e3, t3, !1, n3);
            }, f.prototype.writeInt32LE = function(e3, t3, n3) {
              L(this, e3, t3, !0, n3);
            }, f.prototype.writeInt32BE = function(e3, t3, n3) {
              L(this, e3, t3, !1, n3);
            }, f.prototype.writeFloatLE = function(e3, t3, n3) {
              U(this, e3, t3, !0, n3);
            }, f.prototype.writeFloatBE = function(e3, t3, n3) {
              U(this, e3, t3, !1, n3);
            }, f.prototype.writeDoubleLE = function(e3, t3, n3) {
              x(this, e3, t3, !0, n3);
            }, f.prototype.writeDoubleBE = function(e3, t3, n3) {
              x(this, e3, t3, !1, n3);
            }, f.prototype.fill = function(e3, t3, n3) {
              if (t3 = t3 || 0, n3 = n3 || this.length, d(typeof (e3 = typeof (e3 = e3 || 0) == "string" ? e3.charCodeAt(0) : e3) == "number" && !isNaN(e3), "value is not a number"), d(t3 <= n3, "end < start"), n3 !== t3 && this.length !== 0) {
                d(0 <= t3 && t3 < this.length, "start out of bounds"), d(0 <= n3 && n3 <= this.length, "end out of bounds");
                for (var r2 = t3; r2 < n3; r2++) this[r2] = e3;
              }
            }, f.prototype.inspect = function() {
              for (var e3 = [], t3 = this.length, n3 = 0; n3 < t3; n3++) if (e3[n3] = k(this[n3]), n3 === H.INSPECT_MAX_BYTES) {
                e3[n3 + 1] = "...";
                break;
              }
              return "<Buffer " + e3.join(" ") + ">";
            }, f.prototype.toArrayBuffer = function() {
              if (typeof Uint8Array > "u") throw new Error("Buffer.toArrayBuffer not supported in this browser");
              if (f._useTypedArrays) return new f(this).buffer;
              for (var e3 = new Uint8Array(this.length), t3 = 0, n3 = e3.length; t3 < n3; t3 += 1) e3[t3] = this[t3];
              return e3.buffer;
            };
            var t2 = f.prototype;
            function S(e3, t3, n3) {
              return typeof e3 != "number" ? n3 : t3 <= (e3 = ~~e3) ? t3 : 0 <= e3 || 0 <= (e3 += t3) ? e3 : 0;
            }
            function j(e3) {
              return (e3 = ~~Math.ceil(+e3)) < 0 ? 0 : e3;
            }
            function C(e3) {
              return (Array.isArray || function(e4) {
                return Object.prototype.toString.call(e4) === "[object Array]";
              })(e3);
            }
            function k(e3) {
              return e3 < 16 ? "0" + e3.toString(16) : e3.toString(16);
            }
            function T(e3) {
              for (var t3 = [], n3 = 0; n3 < e3.length; n3++) {
                var r2 = e3.charCodeAt(n3);
                if (r2 <= 127) t3.push(e3.charCodeAt(n3));
                else for (var o2 = n3, i2 = (55296 <= r2 && r2 <= 57343 && n3++, encodeURIComponent(e3.slice(o2, n3 + 1)).substr(1).split("%")), u2 = 0; u2 < i2.length; u2++) t3.push(parseInt(i2[u2], 16));
              }
              return t3;
            }
            function M(e3) {
              return a.toByteArray(e3);
            }
            function c(e3, t3, n3, r2) {
              for (var o2 = 0; o2 < r2 && !(o2 + n3 >= t3.length || o2 >= e3.length); o2++) t3[o2 + n3] = e3[o2];
              return o2;
            }
            function N(e3) {
              try {
                return decodeURIComponent(e3);
              } catch {
                return "�";
              }
            }
            function Y(e3, t3) {
              d(typeof e3 == "number", "cannot write a non-number as a number"), d(0 <= e3, "specified a negative value for writing an unsigned value"), d(e3 <= t3, "value is larger than maximum value for type"), d(Math.floor(e3) === e3, "value has a fractional component");
            }
            function F(e3, t3, n3) {
              d(typeof e3 == "number", "cannot write a non-number as a number"), d(e3 <= t3, "value larger than maximum allowed value"), d(n3 <= e3, "value smaller than minimum allowed value"), d(Math.floor(e3) === e3, "value has a fractional component");
            }
            function D(e3, t3, n3) {
              d(typeof e3 == "number", "cannot write a non-number as a number"), d(e3 <= t3, "value larger than maximum allowed value"), d(n3 <= e3, "value smaller than minimum allowed value");
            }
            function d(e3, t3) {
              if (!e3) throw new Error(t3 || "Failed assertion");
            }
            f._augment = function(e3) {
              return e3._isBuffer = !0, e3._get = e3.get, e3._set = e3.set, e3.get = t2.get, e3.set = t2.set, e3.write = t2.write, e3.toString = t2.toString, e3.toLocaleString = t2.toString, e3.toJSON = t2.toJSON, e3.copy = t2.copy, e3.slice = t2.slice, e3.readUInt8 = t2.readUInt8, e3.readUInt16LE = t2.readUInt16LE, e3.readUInt16BE = t2.readUInt16BE, e3.readUInt32LE = t2.readUInt32LE, e3.readUInt32BE = t2.readUInt32BE, e3.readInt8 = t2.readInt8, e3.readInt16LE = t2.readInt16LE, e3.readInt16BE = t2.readInt16BE, e3.readInt32LE = t2.readInt32LE, e3.readInt32BE = t2.readInt32BE, e3.readFloatLE = t2.readFloatLE, e3.readFloatBE = t2.readFloatBE, e3.readDoubleLE = t2.readDoubleLE, e3.readDoubleBE = t2.readDoubleBE, e3.writeUInt8 = t2.writeUInt8, e3.writeUInt16LE = t2.writeUInt16LE, e3.writeUInt16BE = t2.writeUInt16BE, e3.writeUInt32LE = t2.writeUInt32LE, e3.writeUInt32BE = t2.writeUInt32BE, e3.writeInt8 = t2.writeInt8, e3.writeInt16LE = t2.writeInt16LE, e3.writeInt16BE = t2.writeInt16BE, e3.writeInt32LE = t2.writeInt32LE, e3.writeInt32BE = t2.writeInt32BE, e3.writeFloatLE = t2.writeFloatLE, e3.writeFloatBE = t2.writeFloatBE, e3.writeDoubleLE = t2.writeDoubleLE, e3.writeDoubleBE = t2.writeDoubleBE, e3.fill = t2.fill, e3.inspect = t2.inspect, e3.toArrayBuffer = t2.toArrayBuffer, e3;
            };
          }).call(this, O("lYpoI2"), typeof self < "u" ? self : typeof window < "u" ? window : {}, O("buffer").Buffer, arguments[3], arguments[4], arguments[5], arguments[6], "/node_modules/gulp-browserify/node_modules/buffer/index.js", "/node_modules/gulp-browserify/node_modules/buffer");
        }, { "base64-js": 2, buffer: 3, ieee754: 10, lYpoI2: 11 }], 4: [function(c, d, e) {
          (function(e2, t2, a, n2, r, o, i, u, s2) {
            var a = c("buffer").Buffer, f = 4, l2 = new a(f);
            l2.fill(0), d.exports = { hash: function(e3, t3, n3, r2) {
              for (var o2 = t3((function(e4, t4) {
                e4.length % f != 0 && (n4 = e4.length + (f - e4.length % f), e4 = a.concat([e4, l2], n4));
                for (var n4, r3 = [], o3 = t4 ? e4.readInt32BE : e4.readInt32LE, i3 = 0; i3 < e4.length; i3 += f) r3.push(o3.call(e4, i3));
                return r3;
              })(e3 = a.isBuffer(e3) ? e3 : new a(e3), r2), 8 * e3.length), t3 = r2, i2 = new a(n3), u2 = t3 ? i2.writeInt32BE : i2.writeInt32LE, s3 = 0; s3 < o2.length; s3++) u2.call(i2, o2[s3], 4 * s3, !0);
              return i2;
            } };
          }).call(this, c("lYpoI2"), typeof self < "u" ? self : typeof window < "u" ? window : {}, c("buffer").Buffer, arguments[3], arguments[4], arguments[5], arguments[6], "/node_modules/gulp-browserify/node_modules/crypto-browserify/helpers.js", "/node_modules/gulp-browserify/node_modules/crypto-browserify");
        }, { buffer: 3, lYpoI2: 11 }], 5: [function(v, e, _) {
          (function(l2, c, u, d, h, p, g, y, w) {
            var u = v("buffer").Buffer, e2 = v("./sha"), t2 = v("./sha256"), n2 = v("./rng"), b = { sha1: e2, sha256: t2, md5: v("./md5") }, s2 = 64, a = new u(s2);
            function r(e3, n3) {
              var r2 = b[e3 = e3 || "sha1"], o2 = [];
              return r2 || i("algorithm:", e3, "is not yet supported"), { update: function(e4) {
                return u.isBuffer(e4) || (e4 = new u(e4)), o2.push(e4), e4.length, this;
              }, digest: function(e4) {
                var t3 = u.concat(o2), t3 = n3 ? (function(e5, t4, n4) {
                  u.isBuffer(t4) || (t4 = new u(t4)), u.isBuffer(n4) || (n4 = new u(n4)), t4.length > s2 ? t4 = e5(t4) : t4.length < s2 && (t4 = u.concat([t4, a], s2));
                  for (var r3 = new u(s2), o3 = new u(s2), i2 = 0; i2 < s2; i2++) r3[i2] = 54 ^ t4[i2], o3[i2] = 92 ^ t4[i2];
                  return n4 = e5(u.concat([r3, n4])), e5(u.concat([o3, n4]));
                })(r2, n3, t3) : r2(t3);
                return o2 = null, e4 ? t3.toString(e4) : t3;
              } };
            }
            function i() {
              var e3 = [].slice.call(arguments).join(" ");
              throw new Error([e3, "we accept pull requests", "http://github.com/dominictarr/crypto-browserify"].join(`
`));
            }
            a.fill(0), _.createHash = function(e3) {
              return r(e3);
            }, _.createHmac = r, _.randomBytes = function(e3, t3) {
              if (!t3 || !t3.call) return new u(n2(e3));
              try {
                t3.call(this, void 0, new u(n2(e3)));
              } catch (e4) {
                t3(e4);
              }
            };
            var o, f = ["createCredentials", "createCipher", "createCipheriv", "createDecipher", "createDecipheriv", "createSign", "createVerify", "createDiffieHellman", "pbkdf2"], m = function(e3) {
              _[e3] = function() {
                i("sorry,", e3, "is not implemented yet");
              };
            };
            for (o in f) m(f[o], o);
          }).call(this, v("lYpoI2"), typeof self < "u" ? self : typeof window < "u" ? window : {}, v("buffer").Buffer, arguments[3], arguments[4], arguments[5], arguments[6], "/node_modules/gulp-browserify/node_modules/crypto-browserify/index.js", "/node_modules/gulp-browserify/node_modules/crypto-browserify");
        }, { "./md5": 6, "./rng": 7, "./sha": 8, "./sha256": 9, buffer: 3, lYpoI2: 11 }], 6: [function(w, b, e) {
          (function(e2, r, o, i, u, a, f, l2, y) {
            var t2 = w("./helpers");
            function n2(e3, t3) {
              e3[t3 >> 5] |= 128 << t3 % 32, e3[14 + (t3 + 64 >>> 9 << 4)] = t3;
              for (var n3 = 1732584193, r2 = -271733879, o2 = -1732584194, i2 = 271733878, u2 = 0; u2 < e3.length; u2 += 16) {
                var s3 = n3, a2 = r2, f2 = o2, l3 = i2, n3 = c(n3, r2, o2, i2, e3[u2 + 0], 7, -680876936), i2 = c(i2, n3, r2, o2, e3[u2 + 1], 12, -389564586), o2 = c(o2, i2, n3, r2, e3[u2 + 2], 17, 606105819), r2 = c(r2, o2, i2, n3, e3[u2 + 3], 22, -1044525330);
                n3 = c(n3, r2, o2, i2, e3[u2 + 4], 7, -176418897), i2 = c(i2, n3, r2, o2, e3[u2 + 5], 12, 1200080426), o2 = c(o2, i2, n3, r2, e3[u2 + 6], 17, -1473231341), r2 = c(r2, o2, i2, n3, e3[u2 + 7], 22, -45705983), n3 = c(n3, r2, o2, i2, e3[u2 + 8], 7, 1770035416), i2 = c(i2, n3, r2, o2, e3[u2 + 9], 12, -1958414417), o2 = c(o2, i2, n3, r2, e3[u2 + 10], 17, -42063), r2 = c(r2, o2, i2, n3, e3[u2 + 11], 22, -1990404162), n3 = c(n3, r2, o2, i2, e3[u2 + 12], 7, 1804603682), i2 = c(i2, n3, r2, o2, e3[u2 + 13], 12, -40341101), o2 = c(o2, i2, n3, r2, e3[u2 + 14], 17, -1502002290), n3 = d(n3, r2 = c(r2, o2, i2, n3, e3[u2 + 15], 22, 1236535329), o2, i2, e3[u2 + 1], 5, -165796510), i2 = d(i2, n3, r2, o2, e3[u2 + 6], 9, -1069501632), o2 = d(o2, i2, n3, r2, e3[u2 + 11], 14, 643717713), r2 = d(r2, o2, i2, n3, e3[u2 + 0], 20, -373897302), n3 = d(n3, r2, o2, i2, e3[u2 + 5], 5, -701558691), i2 = d(i2, n3, r2, o2, e3[u2 + 10], 9, 38016083), o2 = d(o2, i2, n3, r2, e3[u2 + 15], 14, -660478335), r2 = d(r2, o2, i2, n3, e3[u2 + 4], 20, -405537848), n3 = d(n3, r2, o2, i2, e3[u2 + 9], 5, 568446438), i2 = d(i2, n3, r2, o2, e3[u2 + 14], 9, -1019803690), o2 = d(o2, i2, n3, r2, e3[u2 + 3], 14, -187363961), r2 = d(r2, o2, i2, n3, e3[u2 + 8], 20, 1163531501), n3 = d(n3, r2, o2, i2, e3[u2 + 13], 5, -1444681467), i2 = d(i2, n3, r2, o2, e3[u2 + 2], 9, -51403784), o2 = d(o2, i2, n3, r2, e3[u2 + 7], 14, 1735328473), n3 = h(n3, r2 = d(r2, o2, i2, n3, e3[u2 + 12], 20, -1926607734), o2, i2, e3[u2 + 5], 4, -378558), i2 = h(i2, n3, r2, o2, e3[u2 + 8], 11, -2022574463), o2 = h(o2, i2, n3, r2, e3[u2 + 11], 16, 1839030562), r2 = h(r2, o2, i2, n3, e3[u2 + 14], 23, -35309556), n3 = h(n3, r2, o2, i2, e3[u2 + 1], 4, -1530992060), i2 = h(i2, n3, r2, o2, e3[u2 + 4], 11, 1272893353), o2 = h(o2, i2, n3, r2, e3[u2 + 7], 16, -155497632), r2 = h(r2, o2, i2, n3, e3[u2 + 10], 23, -1094730640), n3 = h(n3, r2, o2, i2, e3[u2 + 13], 4, 681279174), i2 = h(i2, n3, r2, o2, e3[u2 + 0], 11, -358537222), o2 = h(o2, i2, n3, r2, e3[u2 + 3], 16, -722521979), r2 = h(r2, o2, i2, n3, e3[u2 + 6], 23, 76029189), n3 = h(n3, r2, o2, i2, e3[u2 + 9], 4, -640364487), i2 = h(i2, n3, r2, o2, e3[u2 + 12], 11, -421815835), o2 = h(o2, i2, n3, r2, e3[u2 + 15], 16, 530742520), n3 = p(n3, r2 = h(r2, o2, i2, n3, e3[u2 + 2], 23, -995338651), o2, i2, e3[u2 + 0], 6, -198630844), i2 = p(i2, n3, r2, o2, e3[u2 + 7], 10, 1126891415), o2 = p(o2, i2, n3, r2, e3[u2 + 14], 15, -1416354905), r2 = p(r2, o2, i2, n3, e3[u2 + 5], 21, -57434055), n3 = p(n3, r2, o2, i2, e3[u2 + 12], 6, 1700485571), i2 = p(i2, n3, r2, o2, e3[u2 + 3], 10, -1894986606), o2 = p(o2, i2, n3, r2, e3[u2 + 10], 15, -1051523), r2 = p(r2, o2, i2, n3, e3[u2 + 1], 21, -2054922799), n3 = p(n3, r2, o2, i2, e3[u2 + 8], 6, 1873313359), i2 = p(i2, n3, r2, o2, e3[u2 + 15], 10, -30611744), o2 = p(o2, i2, n3, r2, e3[u2 + 6], 15, -1560198380), r2 = p(r2, o2, i2, n3, e3[u2 + 13], 21, 1309151649), n3 = p(n3, r2, o2, i2, e3[u2 + 4], 6, -145523070), i2 = p(i2, n3, r2, o2, e3[u2 + 11], 10, -1120210379), o2 = p(o2, i2, n3, r2, e3[u2 + 2], 15, 718787259), r2 = p(r2, o2, i2, n3, e3[u2 + 9], 21, -343485551), n3 = g(n3, s3), r2 = g(r2, a2), o2 = g(o2, f2), i2 = g(i2, l3);
              }
              return Array(n3, r2, o2, i2);
            }
            function s2(e3, t3, n3, r2, o2, i2) {
              return g((t3 = g(g(t3, e3), g(r2, i2))) << o2 | t3 >>> 32 - o2, n3);
            }
            function c(e3, t3, n3, r2, o2, i2, u2) {
              return s2(t3 & n3 | ~t3 & r2, e3, t3, o2, i2, u2);
            }
            function d(e3, t3, n3, r2, o2, i2, u2) {
              return s2(t3 & r2 | n3 & ~r2, e3, t3, o2, i2, u2);
            }
            function h(e3, t3, n3, r2, o2, i2, u2) {
              return s2(t3 ^ n3 ^ r2, e3, t3, o2, i2, u2);
            }
            function p(e3, t3, n3, r2, o2, i2, u2) {
              return s2(n3 ^ (t3 | ~r2), e3, t3, o2, i2, u2);
            }
            function g(e3, t3) {
              var n3 = (65535 & e3) + (65535 & t3);
              return (e3 >> 16) + (t3 >> 16) + (n3 >> 16) << 16 | 65535 & n3;
            }
            b.exports = function(e3) {
              return t2.hash(e3, n2, 16);
            };
          }).call(this, w("lYpoI2"), typeof self < "u" ? self : typeof window < "u" ? window : {}, w("buffer").Buffer, arguments[3], arguments[4], arguments[5], arguments[6], "/node_modules/gulp-browserify/node_modules/crypto-browserify/md5.js", "/node_modules/gulp-browserify/node_modules/crypto-browserify");
        }, { "./helpers": 4, buffer: 3, lYpoI2: 11 }], 7: [function(e, l2, t2) {
          (function(e2, t3, n2, r, o, i, u, s2, f) {
            var a;
            l2.exports = a || function(e3) {
              for (var t4, n3 = new Array(e3), r2 = 0; r2 < e3; r2++) (3 & r2) == 0 && (t4 = 4294967296 * Math.random()), n3[r2] = t4 >>> ((3 & r2) << 3) & 255;
              return n3;
            };
          }).call(this, e("lYpoI2"), typeof self < "u" ? self : typeof window < "u" ? window : {}, e("buffer").Buffer, arguments[3], arguments[4], arguments[5], arguments[6], "/node_modules/gulp-browserify/node_modules/crypto-browserify/rng.js", "/node_modules/gulp-browserify/node_modules/crypto-browserify");
        }, { buffer: 3, lYpoI2: 11 }], 8: [function(c, d, e) {
          (function(e2, t2, n2, r, o, s2, a, f, l2) {
            var i = c("./helpers");
            function u(l3, c2) {
              l3[c2 >> 5] |= 128 << 24 - c2 % 32, l3[15 + (c2 + 64 >> 9 << 4)] = c2;
              for (var e3, t3, n3, r2 = Array(80), o2 = 1732584193, i2 = -271733879, u2 = -1732584194, s3 = 271733878, d2 = -1009589776, h = 0; h < l3.length; h += 16) {
                for (var p = o2, g = i2, y = u2, w = s3, b = d2, a2 = 0; a2 < 80; a2++) {
                  r2[a2] = a2 < 16 ? l3[h + a2] : v(r2[a2 - 3] ^ r2[a2 - 8] ^ r2[a2 - 14] ^ r2[a2 - 16], 1);
                  var f2 = m(m(v(o2, 5), (f2 = i2, t3 = u2, n3 = s3, (e3 = a2) < 20 ? f2 & t3 | ~f2 & n3 : !(e3 < 40) && e3 < 60 ? f2 & t3 | f2 & n3 | t3 & n3 : f2 ^ t3 ^ n3)), m(m(d2, r2[a2]), (e3 = a2) < 20 ? 1518500249 : e3 < 40 ? 1859775393 : e3 < 60 ? -1894007588 : -899497514)), d2 = s3, s3 = u2, u2 = v(i2, 30), i2 = o2, o2 = f2;
                }
                o2 = m(o2, p), i2 = m(i2, g), u2 = m(u2, y), s3 = m(s3, w), d2 = m(d2, b);
              }
              return Array(o2, i2, u2, s3, d2);
            }
            function m(e3, t3) {
              var n3 = (65535 & e3) + (65535 & t3);
              return (e3 >> 16) + (t3 >> 16) + (n3 >> 16) << 16 | 65535 & n3;
            }
            function v(e3, t3) {
              return e3 << t3 | e3 >>> 32 - t3;
            }
            d.exports = function(e3) {
              return i.hash(e3, u, 20, !0);
            };
          }).call(this, c("lYpoI2"), typeof self < "u" ? self : typeof window < "u" ? window : {}, c("buffer").Buffer, arguments[3], arguments[4], arguments[5], arguments[6], "/node_modules/gulp-browserify/node_modules/crypto-browserify/sha.js", "/node_modules/gulp-browserify/node_modules/crypto-browserify");
        }, { "./helpers": 4, buffer: 3, lYpoI2: 11 }], 9: [function(c, d, e) {
          (function(e2, t2, n2, r, u, s2, a, f, l2) {
            function b(e3, t3) {
              var n3 = (65535 & e3) + (65535 & t3);
              return (e3 >> 16) + (t3 >> 16) + (n3 >> 16) << 16 | 65535 & n3;
            }
            function o(e3, l3) {
              var c2, d2 = new Array(1116352408, 1899447441, 3049323471, 3921009573, 961987163, 1508970993, 2453635748, 2870763221, 3624381080, 310598401, 607225278, 1426881987, 1925078388, 2162078206, 2614888103, 3248222580, 3835390401, 4022224774, 264347078, 604807628, 770255983, 1249150122, 1555081692, 1996064986, 2554220882, 2821834349, 2952996808, 3210313671, 3336571891, 3584528711, 113926993, 338241895, 666307205, 773529912, 1294757372, 1396182291, 1695183700, 1986661051, 2177026350, 2456956037, 2730485921, 2820302411, 3259730800, 3345764771, 3516065817, 3600352804, 4094571909, 275423344, 430227734, 506948616, 659060556, 883997877, 958139571, 1322822218, 1537002063, 1747873779, 1955562222, 2024104815, 2227730452, 2361852424, 2428436474, 2756734187, 3204031479, 3329325298), t3 = new Array(1779033703, 3144134277, 1013904242, 2773480762, 1359893119, 2600822924, 528734635, 1541459225), n3 = new Array(64);
              e3[l3 >> 5] |= 128 << 24 - l3 % 32, e3[15 + (l3 + 64 >> 9 << 4)] = l3;
              for (var r2, o2, h = 0; h < e3.length; h += 16) {
                for (var i2 = t3[0], u2 = t3[1], s3 = t3[2], p = t3[3], a2 = t3[4], g = t3[5], y = t3[6], w = t3[7], f2 = 0; f2 < 64; f2++) n3[f2] = f2 < 16 ? e3[f2 + h] : b(b(b((o2 = n3[f2 - 2], m(o2, 17) ^ m(o2, 19) ^ v(o2, 10)), n3[f2 - 7]), (o2 = n3[f2 - 15], m(o2, 7) ^ m(o2, 18) ^ v(o2, 3))), n3[f2 - 16]), c2 = b(b(b(b(w, m(o2 = a2, 6) ^ m(o2, 11) ^ m(o2, 25)), a2 & g ^ ~a2 & y), d2[f2]), n3[f2]), r2 = b(m(r2 = i2, 2) ^ m(r2, 13) ^ m(r2, 22), i2 & u2 ^ i2 & s3 ^ u2 & s3), w = y, y = g, g = a2, a2 = b(p, c2), p = s3, s3 = u2, u2 = i2, i2 = b(c2, r2);
                t3[0] = b(i2, t3[0]), t3[1] = b(u2, t3[1]), t3[2] = b(s3, t3[2]), t3[3] = b(p, t3[3]), t3[4] = b(a2, t3[4]), t3[5] = b(g, t3[5]), t3[6] = b(y, t3[6]), t3[7] = b(w, t3[7]);
              }
              return t3;
            }
            var i = c("./helpers"), m = function(e3, t3) {
              return e3 >>> t3 | e3 << 32 - t3;
            }, v = function(e3, t3) {
              return e3 >>> t3;
            };
            d.exports = function(e3) {
              return i.hash(e3, o, 32, !0);
            };
          }).call(this, c("lYpoI2"), typeof self < "u" ? self : typeof window < "u" ? window : {}, c("buffer").Buffer, arguments[3], arguments[4], arguments[5], arguments[6], "/node_modules/gulp-browserify/node_modules/crypto-browserify/sha256.js", "/node_modules/gulp-browserify/node_modules/crypto-browserify");
        }, { "./helpers": 4, buffer: 3, lYpoI2: 11 }], 10: [function(e, t2, f) {
          (function(e2, t3, n2, r, o, i, u, s2, a) {
            f.read = function(e3, t4, n3, r2, o2) {
              var i2, u2, l2 = 8 * o2 - r2 - 1, c = (1 << l2) - 1, d = c >> 1, s3 = -7, a2 = n3 ? o2 - 1 : 0, f2 = n3 ? -1 : 1, o2 = e3[t4 + a2];
              for (a2 += f2, i2 = o2 & (1 << -s3) - 1, o2 >>= -s3, s3 += l2; 0 < s3; i2 = 256 * i2 + e3[t4 + a2], a2 += f2, s3 -= 8) ;
              for (u2 = i2 & (1 << -s3) - 1, i2 >>= -s3, s3 += r2; 0 < s3; u2 = 256 * u2 + e3[t4 + a2], a2 += f2, s3 -= 8) ;
              if (i2 === 0) i2 = 1 - d;
              else {
                if (i2 === c) return u2 ? NaN : 1 / 0 * (o2 ? -1 : 1);
                u2 += Math.pow(2, r2), i2 -= d;
              }
              return (o2 ? -1 : 1) * u2 * Math.pow(2, i2 - r2);
            }, f.write = function(e3, t4, l2, n3, r2, c) {
              var o2, i2, u2 = 8 * c - r2 - 1, s3 = (1 << u2) - 1, a2 = s3 >> 1, d = r2 === 23 ? Math.pow(2, -24) - Math.pow(2, -77) : 0, f2 = n3 ? 0 : c - 1, h = n3 ? 1 : -1, c = t4 < 0 || t4 === 0 && 1 / t4 < 0 ? 1 : 0;
              for (t4 = Math.abs(t4), isNaN(t4) || t4 === 1 / 0 ? (i2 = isNaN(t4) ? 1 : 0, o2 = s3) : (o2 = Math.floor(Math.log(t4) / Math.LN2), t4 * (n3 = Math.pow(2, -o2)) < 1 && (o2--, n3 *= 2), 2 <= (t4 += 1 <= o2 + a2 ? d / n3 : d * Math.pow(2, 1 - a2)) * n3 && (o2++, n3 /= 2), s3 <= o2 + a2 ? (i2 = 0, o2 = s3) : 1 <= o2 + a2 ? (i2 = (t4 * n3 - 1) * Math.pow(2, r2), o2 += a2) : (i2 = t4 * Math.pow(2, a2 - 1) * Math.pow(2, r2), o2 = 0)); 8 <= r2; e3[l2 + f2] = 255 & i2, f2 += h, i2 /= 256, r2 -= 8) ;
              for (o2 = o2 << r2 | i2, u2 += r2; 0 < u2; e3[l2 + f2] = 255 & o2, f2 += h, o2 /= 256, u2 -= 8) ;
              e3[l2 + f2 - h] |= 128 * c;
            };
          }).call(this, e("lYpoI2"), typeof self < "u" ? self : typeof window < "u" ? window : {}, e("buffer").Buffer, arguments[3], arguments[4], arguments[5], arguments[6], "/node_modules/gulp-browserify/node_modules/ieee754/index.js", "/node_modules/gulp-browserify/node_modules/ieee754");
        }, { buffer: 3, lYpoI2: 11 }], 11: [function(e, h, t2) {
          (function(e2, t3, n2, r, o, f, l2, c, d) {
            var i, u, s2;
            function a() {
            }
            (e2 = h.exports = {}).nextTick = (u = typeof window < "u" && window.setImmediate, s2 = typeof window < "u" && window.postMessage && window.addEventListener, u ? function(e3) {
              return window.setImmediate(e3);
            } : s2 ? (i = [], window.addEventListener("message", function(e3) {
              var t4 = e3.source;
              t4 !== window && t4 !== null || e3.data !== "process-tick" || (e3.stopPropagation(), 0 < i.length && i.shift()());
            }, !0), function(e3) {
              i.push(e3), window.postMessage("process-tick", "*");
            }) : function(e3) {
              setTimeout(e3, 0);
            }), e2.title = "browser", e2.browser = !0, e2.env = {}, e2.argv = [], e2.on = a, e2.addListener = a, e2.once = a, e2.off = a, e2.removeListener = a, e2.removeAllListeners = a, e2.emit = a, e2.binding = function(e3) {
              throw new Error("process.binding is not supported");
            }, e2.cwd = function() {
              return "/";
            }, e2.chdir = function(e3) {
              throw new Error("process.chdir is not supported");
            };
          }).call(this, e("lYpoI2"), typeof self < "u" ? self : typeof window < "u" ? window : {}, e("buffer").Buffer, arguments[3], arguments[4], arguments[5], arguments[6], "/node_modules/gulp-browserify/node_modules/process/browser.js", "/node_modules/gulp-browserify/node_modules/process");
        }, { buffer: 3, lYpoI2: 11 }] }, {}, [1])(1);
      });
    }
  });

  // android-entry/entry.ts
  var entry_exports = {};
  __export(entry_exports, {
    UPSTREAM: () => UPSTREAM,
    appraise: () => appraise,
    configure: () => configure,
    leagues: () => leagues,
    ninja: () => ninja,
    ninjaMany: () => ninjaMany,
    resetSessions: () => resetSessions,
    search: () => search,
    tradeListings: () => tradeListings,
    tradeSearch: () => tradeSearch,
    warm: () => warm
  });

  // core/src/http/RateLimiter.ts
  var RateLimiter = class {
    constructor(max, window2) {
      this.max = max;
      this.window = window2;
    }
    max;
    window;
    stack = [];
    queue = { value: 0 };
    _listeners = /* @__PURE__ */ new Set();
    /** 每次 stack / queue 變動時通知(給 UI 用;core 內部不依賴它)。回傳取消函式。 */
    subscribe(cb) {
      return this._listeners.add(cb), () => {
        this._listeners.delete(cb);
      };
    }
    _notify() {
      for (let cb of this._listeners) cb();
    }
    _destroyed = !1;
    wait(borrow = !0) {
      return this._wait(borrow);
    }
    async _wait(borrow) {
      if (this._destroyed) throw new Error("RateLimiter is no longer active");
      if (this.isFullyUtilized) {
        this.queue.value++, this._notify();
        try {
          await this.stack[0].promise;
        } finally {
          this.queue.value--, this._notify();
        }
        return this._wait(borrow);
      } else
        borrow && this.push();
    }
    push() {
      let handle = new ResourceHandle(this.window * 1e3, () => {
        let idx = this.stack.indexOf(handle);
        idx !== -1 && (this.stack.splice(idx, 1), this._notify());
      });
      this.stack.push(handle), this._notify();
    }
    static async waitMulti(limiters) {
      let _limiters = Array.from(limiters);
      try {
        await Promise.all(_limiters.map((rl) => rl.wait(!1)));
      } catch (e) {
        if (e instanceof Error && e.message === "RateLimiter is no longer active")
          return this.waitMulti(limiters);
        throw e;
      }
      if (_limiters.every((rl) => !rl.isFullyUtilized))
        _limiters.forEach((rl) => {
          rl.wait();
        });
      else
        return this.waitMulti(limiters);
    }
    static estimateTime(count, limiters, ignoreState = !1) {
      let simulation;
      {
        let now2 = Date.now();
        simulation = Array.from(limiters).map((l2) => ({
          max: l2.max,
          window: l2.window,
          stack: ignoreState ? [] : l2.stack.map((entry) => entry.releasedAt - now2).sort((a, b) => a - b)
        }));
      }
      let total = 0;
      for (; count--; ) {
        for (; simulation.some((limit) => limit.stack.length >= limit.max); ) {
          let waitTime = simulation.reduce((ms, limit) => limit.stack.length >= limit.max ? Math.max(limit.stack[0] - total, ms) : ms, 0);
          total += waitTime;
          for (let limit of simulation)
            limit.stack = limit.stack.filter((time) => time > total);
        }
        for (let limit of simulation)
          limit.stack.push(total + limit.window * 1e3);
      }
      return total;
    }
    isEqualLimit(other) {
      return this.max === other.max && this.window === other.window;
    }
    get isFullyUtilized() {
      return !this.available;
    }
    get available() {
      return Math.max(this.max - this.stack.length, 0);
    }
    destroy() {
      this._destroyed = !0, this.queue.value && this.stack[0].cancel(new Error("RateLimiter is no longer active"));
    }
    toString() {
      return `RateLimiter<max=${this.max}:window=${this.window}>: (stack=${this.stack.length},queue=${this.queue.value})`;
    }
  }, ResourceHandle = class {
    borrowedAt;
    releasedAt;
    promise;
    _tmid;
    _cb;
    _resolve;
    _reject;
    constructor(millis, cb) {
      this.borrowedAt = Date.now(), this.releasedAt = this.borrowedAt + millis, this._cb = cb, this.promise = new Promise((resolve, reject) => {
        this._resolve = resolve, this._reject = reject, this._tmid = setTimeout(() => {
          this._cb(), this._resolve();
        }, millis);
      });
    }
    cancel(reason) {
      clearTimeout(this._tmid), this._cb(), this._reject(reason);
    }
  };

  // core/src/http/Cache.ts
  var import_object_hash = __toESM(require_object_hash(), 1), CACHE_TTL = 300, Cache = class {
    cached = /* @__PURE__ */ new Map();
    currency = "";
    get(key) {
      let _key = import_object_hash.default.sha1(JSON.parse(JSON.stringify(key)));
      return this.cached.get(_key);
    }
    set(key, value, ttl) {
      let _key = import_object_hash.default.sha1(JSON.parse(JSON.stringify(key)));
      this.cached.set(_key, value), setTimeout(() => {
        this.cached.delete(_key);
      }, ttl * 1e3);
    }
    /**
     * Exiled Exchange 2(PoE2)的增補,邏輯照抄:交易結果換算用的幣別變了就整個清掉,
     * 否則會拿到以舊幣別換算的快取價格。PoE1 的呼叫端不會用到。
     */
    purgeIfDifferentCurrency(currency) {
      !currency || this.currency === currency || (this.currency = currency, this.cached.clear());
    }
    static deriveTtl(...limits) {
      return limits.length ? CACHE_TTL : 0;
    }
  };

  // core/src/http/retry-after.ts
  function parseRetryAfter(headers, fallbackSeconds = 60) {
    let raw = headers.get("retry-after");
    if (!raw) return fallbackSeconds;
    let n2 = Number(raw);
    if (Number.isFinite(n2) && n2 >= 0) return n2;
    let at = Date.parse(raw);
    return Number.isNaN(at) ? fallbackSeconds : Math.max(0, Math.ceil((at - Date.now()) / 1e3));
  }
  function withRetryAfter(http2, opts = {}) {
    let maxWait = opts.maxWaitSeconds ?? 60, sleep = opts.sleep ?? ((ms) => new Promise((resolve) => setTimeout(resolve, ms)));
    return async (url, init2) => {
      let first = await http2(url, init2);
      if (first.status !== 429) return first;
      let seconds = parseRetryAfter(first.headers);
      return seconds > maxWait ? first : (opts.onWait?.(seconds), await sleep(seconds * 1e3), http2(url, init2));
    };
  }

  // core/src/realm/config.ts
  var REALMS = {
    intl: { id: "intl", host: "www.pathofexile.com", queryLang: "en", label: "International" },
    tw: { id: "tw", host: "pathofexile.tw", queryLang: "cmn-Hant", label: "台服 (Garena)" }
  }, REALM_IDS = Object.keys(REALMS);
  function useEnglishNames(realm, clientLanguage) {
    return REALMS[realm].queryLang === "en" && clientLanguage !== "en";
  }
  function apiBase(realm) {
    return `https://${REALMS[realm].host}`;
  }
  var TRADE_PATHS = {
    poe1: { api: "/api/trade", web: "/trade" },
    poe2: { api: "/api/trade2", web: "/trade2" }
  };
  function tradeApiBase(realm, game) {
    return `${apiBase(realm)}${TRADE_PATHS[game].api}`;
  }

  // core/src/realm/leagues.ts
  var PERMANENT_SC = ["Standard", "標準模式"], PERMANENT_HC = ["Hardcore", "專家模式"];
  function leaguesUrl(realm, game = "poe1") {
    return game === "poe2" ? `${tradeApiBase(realm, "poe2")}/data/leagues` : `${apiBase(realm)}/api/leagues?type=main&realm=pc`;
  }
  function filterTradeLeagues(leagues2) {
    return leagues2.filter((league) => !PERMANENT_HC.includes(league.id) && !league.rules.some((rule) => rule.id === "NoParties" || rule.id === "HardMode" && !league.event)).map((league) => ({ id: league.id, isPopular: !0 }));
  }
  function mapTrade2Leagues(body) {
    return body.result.map((league) => ({ id: league.id, isPopular: !0, text: league.text }));
  }
  function isPrivateLeague(id) {
    return id.includes("Ruthless") ? !0 : /\(PL\d+\)$/.test(id);
  }
  function isHardcoreLeague(id) {
    return id.startsWith("HC ") || id.startsWith("Hardcore") || PERMANENT_HC.some((hc) => id.startsWith(hc));
  }
  function isChallengeSoftcoreLeague(id) {
    return !(PERMANENT_SC.includes(id) || PERMANENT_HC.includes(id) || isHardcoreLeague(id) || /\bSSF\b|Solo Self-Found|Ruthless/.test(id));
  }
  function pickLeague(list, current, game = "poe1") {
    if (current && (list.some((l2) => l2.id === current) || isPrivateLeague(current))) return current;
    let challenge = list.find((l2) => isChallengeSoftcoreLeague(l2.id));
    if (challenge) return challenge.id;
    let standard = list.find((l2) => PERMANENT_SC.includes(l2.id));
    return standard ? standard.id : list[0]?.id;
  }
  async function fetchLeagues(http2, realm, game = "poe1") {
    let response = await http2(leaguesUrl(realm, game), { headers: { Accept: "application/json" } });
    if (!response.ok)
      throw new Error(`leagues ${game}/${realm}: HTTP ${response.status} ${JSON.stringify(Object.fromEntries(response.headers))}`);
    return game === "poe2" ? mapTrade2Leagues(await response.json()) : filterTradeLeagues(await response.json());
  }

  // core/src/realm/item-language.ts
  function markersFromClientStrings(strings) {
    if (!strings || typeof strings != "object") return;
    let s2 = strings, itemClass = s2.ITEM_CLASS, rarity = s2.RARITY;
    if (!(typeof itemClass != "string" || typeof rarity != "string") && !(!labelStem(itemClass) || !labelStem(rarity)))
      return { itemClass, rarity };
  }
  function labelStem(label) {
    return label.replace(/[\s:：]+$/u, "");
  }
  function lineHasLabel(line, label) {
    let stem = labelStem(label);
    if (!stem || !line.startsWith(stem)) return !1;
    let next = line.charAt(stem.length);
    return next === ":" || next === "：";
  }
  var HEADER_LINES = 4;
  function detectItemTextLanguage(text, markers2) {
    let lines = [];
    for (let raw of text.split(/\r?\n/)) {
      let line = raw.trim();
      if (line && (line.startsWith("--------") || (lines.push(line), lines.length >= HEADER_LINES)))
        break;
    }
    if (!lines.length) return;
    let langs = Object.keys(markers2);
    for (let field of ["itemClass", "rarity"]) {
      let hits = langs.filter((lang) => {
        let m = markers2[lang];
        return m != null && lines.some((line) => lineHasLabel(line, m[field]));
      });
      if (hits.length === 1) return hits[0];
      if (hits.length > 1) return;
    }
  }
  function chooseParseLanguage(realm, clientLanguage, detected) {
    return realm !== "intl" ? clientLanguage : detected ?? clientLanguage;
  }

  // node_modules/@sindresorhus/fnv1a/index.js
  var FNV_PRIMES = {
    32: 16777619n,
    64: 1099511628211n,
    128: 309485009821345068724781371n,
    256: 374144419156711147060143317175368453031918731002211n,
    512: 35835915874844867368919076489095108449946327955754392558399825615420669938882575126094039892345713852759n,
    1024: 5016456510113118655434598811035278955030765345404790744303017523831112055108147451509157692220295382716162651878526895249385292291816524375083746691371804094271873160484737966720260389217684476157468082573n
  }, FNV_OFFSETS = {
    32: 2166136261n,
    64: 14695981039346656037n,
    128: 144066263297769815596495629667062367629n,
    256: 100029257958052580907070968620625704837092796014241193945225284501741471925557n,
    512: 9659303129496669498009435400716310466090418745672637896108374329434462657994582932197716438449813051892206539805784495328239340083876191928701583869517785n,
    1024: 14197795064947621068722070641403218320880622795441933960878474914617582723252296732303717722150864096521202355549365628174669108571814760471015076148029755969804077320157692458563003215304957150157403644460363550505412711285966361610267868082893823963790439336411086884584107735010676915n
  }, cachedEncoder = new globalThis.TextEncoder();
  function fnv1aUint8Array(uint8Array, size) {
    let fnvPrime = FNV_PRIMES[size], hash2 = FNV_OFFSETS[size];
    for (let index = 0; index < uint8Array.length; index++)
      hash2 ^= BigInt(uint8Array[index]), hash2 = BigInt.asUintN(size, hash2 * fnvPrime);
    return hash2;
  }
  function fnv1aEncodeInto(string, size, utf8Buffer) {
    if (utf8Buffer.length === 0)
      throw new Error("The `utf8Buffer` option must have a length greater than zero");
    let fnvPrime = FNV_PRIMES[size], hash2 = FNV_OFFSETS[size], remaining = string;
    for (; remaining.length > 0; ) {
      let result = cachedEncoder.encodeInto(remaining, utf8Buffer);
      remaining = remaining.slice(result.read);
      for (let index = 0; index < result.written; index++)
        hash2 ^= BigInt(utf8Buffer[index]), hash2 = BigInt.asUintN(size, hash2 * fnvPrime);
    }
    return hash2;
  }
  function fnv1a(value, { size = 32, utf8Buffer } = {}) {
    if (!FNV_PRIMES[size])
      throw new Error("The `size` option must be one of 32, 64, 128, 256, 512, or 1024");
    if (typeof value == "string") {
      if (utf8Buffer)
        return fnv1aEncodeInto(value, size, utf8Buffer);
      value = cachedEncoder.encode(value);
    }
    return fnv1aUint8Array(value, size);
  }

  // poe1/src/assets/data/index.ts
  var dataSource;
  function configureDataSource(source2) {
    dataSource = source2;
  }
  function source() {
    if (!dataSource) throw new Error("資料來源未設定:先呼叫 configureDataSource()");
    return dataSource;
  }
  var ITEM_DROP, CLIENT_STRINGS, CLIENT_STRINGS_REF, ITEM_BY_TRANSLATED = () => {
  }, ITEM_BY_REF = () => {
  }, ITEMS_ITERATOR = function* () {
  }, ALTQ_GEM_NAMES = function* () {
  }, REPLICA_UNIQUE_NAMES = function* () {
  }, STAT_BY_MATCH_STR = () => {
  }, STAT_BY_MATCH_STR_V2 = () => {
  }, STAT_BY_REF_V2 = () => {
  }, STATS_ITERATOR = function* () {
  };
  function dataBinarySearch(data, value, rowOffset, rowSize) {
    let left = 0, right = data.length / rowSize - 1;
    for (; left <= right; ) {
      let mid = Math.floor((left + right) / 2), midValue = data[mid * rowSize + rowOffset];
      if (midValue < value)
        left = mid + 1;
      else if (midValue > value)
        right = mid - 1;
      else
        return mid;
    }
    return -1;
  }
  function ndjsonFindLines(ndjson) {
    return function* (searchString, andIncludes = []) {
      let start = 0;
      for (; start !== ndjson.length; ) {
        let matchPos = ndjson.indexOf(searchString, start);
        if (matchPos === -1) break;
        start = ndjson.lastIndexOf(`
`, matchPos) + 1;
        let end = ndjson.indexOf(`
`, matchPos), jsonLine = ndjson.slice(start, end);
        andIncludes.every((str2) => jsonLine.includes(str2)) && (yield JSON.parse(jsonLine)), start = end + 1;
      }
    };
  }
  function itemNamesFromLines(items) {
    let cached = "";
    return function* () {
      if (!cached.length)
        for (let item of items)
          cached += item.name + `
`;
      let start = 0;
      for (; start !== cached.length; ) {
        let end = cached.indexOf(`
`, start);
        yield cached.slice(start, end), start = end + 1;
      }
    };
  }
  async function loadItems(language) {
    let ndjson = await source().text(`${language}/items.ndjson`), INDEX_WIDTH = 2, indexNames = new Uint32Array(await source().binary(`${language}/items-name.index.bin`)), indexRefNames = new Uint32Array(await source().binary(`${language}/items-ref.index.bin`));
    function commonFind(index, prop) {
      let rowCount = index.length / INDEX_WIDTH;
      return function(ns, name) {
        let hash2 = Number(fnv1a(`${ns}::${name}`, { size: 32 })), row = dataBinarySearch(index, hash2, 0, INDEX_WIDTH);
        if (row === -1) return;
        for (; row > 0 && index[(row - 1) * INDEX_WIDTH] === hash2; ) row -= 1;
        let offsets = [];
        for (let r = row; r < rowCount && index[r * INDEX_WIDTH] === hash2; r += 1)
          offsets.push(index[r * INDEX_WIDTH + 1]);
        offsets.sort((a, b) => a - b);
        let out = [], seen = /* @__PURE__ */ new Set();
        for (let offset2 of offsets) {
          let start = offset2;
          for (; start !== ndjson.length && !seen.has(start); ) {
            seen.add(start);
            let end = ndjson.indexOf(`
`, start), record = JSON.parse(ndjson.slice(start, end));
            if (record.namespace === ns && record[prop] === name) {
              if (out.push(record), !record.disc && !record.unique) break;
            } else
              break;
            start = end + 1;
          }
        }
        return out;
      };
    }
    ITEM_BY_TRANSLATED = commonFind(indexNames, "name"), ITEM_BY_REF = commonFind(indexRefNames, "refName"), ITEMS_ITERATOR = ndjsonFindLines(ndjson), ALTQ_GEM_NAMES = itemNamesFromLines(ITEMS_ITERATOR('altQuality":["Anomalous')), REPLICA_UNIQUE_NAMES = itemNamesFromLines(ITEMS_ITERATOR('refName":"Replica'));
  }
  async function loadStats(language) {
    let ndjson = await source().text(`${language}/stats.ndjson`), INDEX_WIDTH = 2, indexRef = new Uint32Array(await source().binary(`${language}/stats-ref.index.bin`)), indexMatcher = new Uint32Array(await source().binary(`${language}/stats-matcher.index.bin`));
    STAT_BY_REF_V2 = function(ref) {
      let start = dataBinarySearch(indexRef, Number(fnv1a(ref, { size: 32 })), 0, INDEX_WIDTH);
      if (start === -1) return;
      start = indexRef[start * INDEX_WIDTH + 1];
      let end = ndjson.indexOf(`
`, start);
      return JSON.parse(ndjson.slice(start, end));
    }, STAT_BY_MATCH_STR_V2 = function(matchStr) {
      let start = dataBinarySearch(indexMatcher, Number(fnv1a(matchStr, { size: 32 })), 0, INDEX_WIDTH);
      if (start === -1) return;
      start = indexMatcher[start * INDEX_WIDTH + 1];
      let end = ndjson.indexOf(`
`, start), statOrGroup = JSON.parse(ndjson.slice(start, end));
      if (("stats" in statOrGroup ? statOrGroup.stats : [statOrGroup]).some((stat2) => stat2.matchers.some((m) => m.string === matchStr || m.advanced === matchStr)))
        return statOrGroup;
    }, STAT_BY_MATCH_STR = function(matchStr) {
      let statOrGroup = STAT_BY_MATCH_STR_V2(matchStr);
      if (!statOrGroup) return;
      let stat2;
      if ("stats" in statOrGroup) {
        let stats = statOrGroup.stats.filter((stat3) => stat3.matchers.some((m) => m.string === matchStr || m.advanced === matchStr));
        if (stats.length !== 1) return;
        stat2 = stats[0];
      } else
        stat2 = statOrGroup;
      let matcher = stat2.matchers.find((m) => m.string === matchStr || m.advanced === matchStr);
      return { stat: stat2, matcher };
    };
    let _STATS_ITERATOR = ndjsonFindLines(ndjson);
    STATS_ITERATOR = function* (includes, andIncludes) {
      for (let statOrGroup of _STATS_ITERATOR(includes, andIncludes))
        if ("stats" in statOrGroup)
          for (let stat2 of statOrGroup.stats)
            yield stat2;
        else
          yield statOrGroup;
    };
  }
  function pseudoStatByRef(ref) {
    let statOrGroup = STAT_BY_REF_V2(ref);
    return statOrGroup != null && "stats" in statOrGroup ? statOrGroup.stats.find((stat2) => stat2.ref === ref && "pseudo" in stat2.trade.ids) : statOrGroup;
  }
  var DELAYED_STAT_VALIDATION = /* @__PURE__ */ new Set();
  function stat(text) {
    return DELAYED_STAT_VALIDATION.add(text), text;
  }
  async function init(lang) {
    CLIENT_STRINGS_REF = await source().module("en/client_strings.js"), ITEM_DROP = JSON.parse(await source().text("item-drop.json")), await loadForLang(lang);
    for (let text of DELAYED_STAT_VALIDATION) {
      let statOrGroup = STAT_BY_REF_V2(text);
      if (!statOrGroup)
        throw new Error(`Cannot find stat: ${text}`);
      if ("stats" in statOrGroup && // other languages are allowed to have unrelated stats grouped with our `ref`
      lang === "en" && statOrGroup.stats.some((stat2) => stat2.ref !== text))
        throw new Error(`Some stats have different ref text: ${text}`);
    }
    DELAYED_STAT_VALIDATION.clear();
  }
  async function loadForLang(lang) {
    PRIMARY_LANG = void 0, await activateLangData(lang), PRIMARY_LANG = lang;
  }
  var LANG_SETS = /* @__PURE__ */ new Map(), ACTIVE_LANG, PRIMARY_LANG;
  function captureLangSet(lang, ds) {
    return {
      lang,
      source: ds,
      CLIENT_STRINGS,
      ITEM_BY_TRANSLATED,
      ITEM_BY_REF,
      ITEMS_ITERATOR,
      ALTQ_GEM_NAMES,
      REPLICA_UNIQUE_NAMES,
      STAT_BY_MATCH_STR,
      STAT_BY_MATCH_STR_V2,
      STAT_BY_REF_V2,
      STATS_ITERATOR
    };
  }
  function applyLangSet(set) {
    CLIENT_STRINGS = set.CLIENT_STRINGS, ITEM_BY_TRANSLATED = set.ITEM_BY_TRANSLATED, ITEM_BY_REF = set.ITEM_BY_REF, ITEMS_ITERATOR = set.ITEMS_ITERATOR, ALTQ_GEM_NAMES = set.ALTQ_GEM_NAMES, REPLICA_UNIQUE_NAMES = set.REPLICA_UNIQUE_NAMES, STAT_BY_MATCH_STR = set.STAT_BY_MATCH_STR, STAT_BY_MATCH_STR_V2 = set.STAT_BY_MATCH_STR_V2, STAT_BY_REF_V2 = set.STAT_BY_REF_V2, STATS_ITERATOR = set.STATS_ITERATOR, ACTIVE_LANG = set.lang;
  }
  async function activateLangData(lang) {
    let ds = source();
    for (let [key, set2] of LANG_SETS) set2.source !== ds && LANG_SETS.delete(key);
    if (ACTIVE_LANG === lang && LANG_SETS.get(lang)?.source === ds) return;
    let cached = LANG_SETS.get(lang);
    if (cached) {
      applyLangSet(cached);
      return;
    }
    let prev = ACTIVE_LANG !== void 0 ? LANG_SETS.get(ACTIVE_LANG) : void 0;
    ACTIVE_LANG = void 0;
    try {
      CLIENT_STRINGS = await source().module(`${lang}/client_strings.js`), await loadItems(lang), await loadStats(lang);
    } catch (e) {
      throw prev && applyLangSet(prev), e;
    }
    let set = captureLangSet(lang, ds);
    LANG_SETS.set(lang, set), ACTIVE_LANG = lang;
  }
  async function clientStringsFor(lang) {
    let ds = source(), set = LANG_SETS.get(lang);
    return set && set.source === ds ? set.CLIENT_STRINGS : await ds.module(`${lang}/client_strings.js`);
  }

  // node_modules/neverthrow/dist/index.es.js
  var defaultErrorConfig = {
    withStackTrace: !1
  }, createNeverThrowError = (message, result, config = defaultErrorConfig) => {
    let data = result.isOk() ? { type: "Ok", value: result.value } : { type: "Err", value: result.error }, maybeStack = config.withStackTrace ? new Error().stack : void 0;
    return {
      data,
      message,
      stack: maybeStack
    };
  };
  function __awaiter(thisArg, _arguments, P, generator) {
    function adopt(value) {
      return value instanceof P ? value : new P(function(resolve) {
        resolve(value);
      });
    }
    return new (P || (P = Promise))(function(resolve, reject) {
      function fulfilled(value) {
        try {
          step(generator.next(value));
        } catch (e) {
          reject(e);
        }
      }
      function rejected(value) {
        try {
          step(generator.throw(value));
        } catch (e) {
          reject(e);
        }
      }
      function step(result) {
        result.done ? resolve(result.value) : adopt(result.value).then(fulfilled, rejected);
      }
      step((generator = generator.apply(thisArg, _arguments || [])).next());
    });
  }
  function __values(o) {
    var s2 = typeof Symbol == "function" && Symbol.iterator, m = s2 && o[s2], i = 0;
    if (m) return m.call(o);
    if (o && typeof o.length == "number") return {
      next: function() {
        return o && i >= o.length && (o = void 0), { value: o && o[i++], done: !o };
      }
    };
    throw new TypeError(s2 ? "Object is not iterable." : "Symbol.iterator is not defined.");
  }
  function __await(v) {
    return this instanceof __await ? (this.v = v, this) : new __await(v);
  }
  function __asyncGenerator(thisArg, _arguments, generator) {
    if (!Symbol.asyncIterator) throw new TypeError("Symbol.asyncIterator is not defined.");
    var g = generator.apply(thisArg, _arguments || []), i, q = [];
    return i = Object.create((typeof AsyncIterator == "function" ? AsyncIterator : Object).prototype), verb("next"), verb("throw"), verb("return", awaitReturn), i[Symbol.asyncIterator] = function() {
      return this;
    }, i;
    function awaitReturn(f) {
      return function(v) {
        return Promise.resolve(v).then(f, reject);
      };
    }
    function verb(n2, f) {
      g[n2] && (i[n2] = function(v) {
        return new Promise(function(a, b) {
          q.push([n2, v, a, b]) > 1 || resume(n2, v);
        });
      }, f && (i[n2] = f(i[n2])));
    }
    function resume(n2, v) {
      try {
        step(g[n2](v));
      } catch (e) {
        settle(q[0][3], e);
      }
    }
    function step(r) {
      r.value instanceof __await ? Promise.resolve(r.value.v).then(fulfill, reject) : settle(q[0][2], r);
    }
    function fulfill(value) {
      resume("next", value);
    }
    function reject(value) {
      resume("throw", value);
    }
    function settle(f, v) {
      f(v), q.shift(), q.length && resume(q[0][0], q[0][1]);
    }
  }
  function __asyncDelegator(o) {
    var i, p;
    return i = {}, verb("next"), verb("throw", function(e) {
      throw e;
    }), verb("return"), i[Symbol.iterator] = function() {
      return this;
    }, i;
    function verb(n2, f) {
      i[n2] = o[n2] ? function(v) {
        return (p = !p) ? { value: __await(o[n2](v)), done: !1 } : f ? f(v) : v;
      } : f;
    }
  }
  function __asyncValues(o) {
    if (!Symbol.asyncIterator) throw new TypeError("Symbol.asyncIterator is not defined.");
    var m = o[Symbol.asyncIterator], i;
    return m ? m.call(o) : (o = typeof __values == "function" ? __values(o) : o[Symbol.iterator](), i = {}, verb("next"), verb("throw"), verb("return"), i[Symbol.asyncIterator] = function() {
      return this;
    }, i);
    function verb(n2) {
      i[n2] = o[n2] && function(v) {
        return new Promise(function(resolve, reject) {
          v = o[n2](v), settle(resolve, reject, v.done, v.value);
        });
      };
    }
    function settle(resolve, reject, d, v) {
      Promise.resolve(v).then(function(v2) {
        resolve({ value: v2, done: d });
      }, reject);
    }
  }
  var ResultAsync = class _ResultAsync {
    constructor(res) {
      this._promise = res;
    }
    static fromSafePromise(promise) {
      let newPromise = promise.then((value) => new Ok(value));
      return new _ResultAsync(newPromise);
    }
    static fromPromise(promise, errorFn) {
      let newPromise = promise.then((value) => new Ok(value)).catch((e) => new Err(errorFn(e)));
      return new _ResultAsync(newPromise);
    }
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    static fromThrowable(fn, errorFn) {
      return (...args) => new _ResultAsync(__awaiter(this, void 0, void 0, function* () {
        try {
          return new Ok(yield fn(...args));
        } catch (error) {
          return new Err(errorFn ? errorFn(error) : error);
        }
      }));
    }
    static combine(asyncResultList) {
      return combineResultAsyncList(asyncResultList);
    }
    static combineWithAllErrors(asyncResultList) {
      return combineResultAsyncListWithAllErrors(asyncResultList);
    }
    map(f) {
      return new _ResultAsync(this._promise.then((res) => __awaiter(this, void 0, void 0, function* () {
        return res.isErr() ? new Err(res.error) : new Ok(yield f(res.value));
      })));
    }
    andThrough(f) {
      return new _ResultAsync(this._promise.then((res) => __awaiter(this, void 0, void 0, function* () {
        if (res.isErr())
          return new Err(res.error);
        let newRes = yield f(res.value);
        return newRes.isErr() ? new Err(newRes.error) : new Ok(res.value);
      })));
    }
    andTee(f) {
      return new _ResultAsync(this._promise.then((res) => __awaiter(this, void 0, void 0, function* () {
        if (res.isErr())
          return new Err(res.error);
        try {
          yield f(res.value);
        } catch {
        }
        return new Ok(res.value);
      })));
    }
    orTee(f) {
      return new _ResultAsync(this._promise.then((res) => __awaiter(this, void 0, void 0, function* () {
        if (res.isOk())
          return new Ok(res.value);
        try {
          yield f(res.error);
        } catch {
        }
        return new Err(res.error);
      })));
    }
    mapErr(f) {
      return new _ResultAsync(this._promise.then((res) => __awaiter(this, void 0, void 0, function* () {
        return res.isOk() ? new Ok(res.value) : new Err(yield f(res.error));
      })));
    }
    // eslint-disable-next-line @typescript-eslint/no-explicit-any, @typescript-eslint/explicit-module-boundary-types
    andThen(f) {
      return new _ResultAsync(this._promise.then((res) => {
        if (res.isErr())
          return new Err(res.error);
        let newValue = f(res.value);
        return newValue instanceof _ResultAsync ? newValue._promise : newValue;
      }));
    }
    // eslint-disable-next-line @typescript-eslint/no-explicit-any, @typescript-eslint/explicit-module-boundary-types
    orElse(f) {
      return new _ResultAsync(this._promise.then((res) => __awaiter(this, void 0, void 0, function* () {
        return res.isErr() ? f(res.error) : new Ok(res.value);
      })));
    }
    match(ok2, _err) {
      return this._promise.then((res) => res.match(ok2, _err));
    }
    unwrapOr(t2) {
      return this._promise.then((res) => res.unwrapOr(t2));
    }
    /**
     * @deprecated will be removed in 9.0.0.
     *
     * You can use `safeTry` without this method.
     * @example
     * ```typescript
     * safeTry(async function* () {
     *   const okValue = yield* yourResult
     * })
     * ```
     * Emulates Rust's `?` operator in `safeTry`'s body. See also `safeTry`.
     */
    safeUnwrap() {
      return __asyncGenerator(this, arguments, function* () {
        return yield __await(yield __await(yield* __asyncDelegator(__asyncValues(yield __await(this._promise.then((res) => res.safeUnwrap()))))));
      });
    }
    // Makes ResultAsync implement PromiseLike<Result>
    then(successCallback, failureCallback) {
      return this._promise.then(successCallback, failureCallback);
    }
    [Symbol.asyncIterator]() {
      return __asyncGenerator(this, arguments, function* () {
        let result = yield __await(this._promise);
        return result.isErr() && (yield yield __await(errAsync(result.error))), yield __await(result.value);
      });
    }
  };
  function errAsync(err2) {
    return new ResultAsync(Promise.resolve(new Err(err2)));
  }
  var fromPromise = ResultAsync.fromPromise, fromSafePromise = ResultAsync.fromSafePromise, fromAsyncThrowable = ResultAsync.fromThrowable, combineResultList = (resultList) => {
    let acc = ok([]);
    for (let result of resultList)
      if (result.isErr()) {
        acc = err(result.error);
        break;
      } else
        acc.map((list) => list.push(result.value));
    return acc;
  }, combineResultAsyncList = (asyncResultList) => ResultAsync.fromSafePromise(Promise.all(asyncResultList)).andThen(combineResultList), combineResultListWithAllErrors = (resultList) => {
    let acc = ok([]);
    for (let result of resultList)
      result.isErr() && acc.isErr() ? acc.error.push(result.error) : result.isErr() && acc.isOk() ? acc = err([result.error]) : result.isOk() && acc.isOk() && acc.value.push(result.value);
    return acc;
  }, combineResultAsyncListWithAllErrors = (asyncResultList) => ResultAsync.fromSafePromise(Promise.all(asyncResultList)).andThen(combineResultListWithAllErrors), Result;
  (function(Result3) {
    function fromThrowable2(fn, errorFn) {
      return (...args) => {
        try {
          let result = fn(...args);
          return ok(result);
        } catch (e) {
          return err(errorFn ? errorFn(e) : e);
        }
      };
    }
    Result3.fromThrowable = fromThrowable2;
    function combine(resultList) {
      return combineResultList(resultList);
    }
    Result3.combine = combine;
    function combineWithAllErrors(resultList) {
      return combineResultListWithAllErrors(resultList);
    }
    Result3.combineWithAllErrors = combineWithAllErrors;
  })(Result || (Result = {}));
  function ok(value) {
    return new Ok(value);
  }
  function err(err2) {
    return new Err(err2);
  }
  var Ok = class {
    constructor(value) {
      this.value = value;
    }
    isOk() {
      return !0;
    }
    isErr() {
      return !this.isOk();
    }
    map(f) {
      return ok(f(this.value));
    }
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    mapErr(_f) {
      return ok(this.value);
    }
    // eslint-disable-next-line @typescript-eslint/no-explicit-any, @typescript-eslint/explicit-module-boundary-types
    andThen(f) {
      return f(this.value);
    }
    // eslint-disable-next-line @typescript-eslint/no-explicit-any, @typescript-eslint/explicit-module-boundary-types
    andThrough(f) {
      return f(this.value).map((_value) => this.value);
    }
    andTee(f) {
      try {
        f(this.value);
      } catch {
      }
      return ok(this.value);
    }
    orTee(_f) {
      return ok(this.value);
    }
    // eslint-disable-next-line @typescript-eslint/no-explicit-any, @typescript-eslint/explicit-module-boundary-types
    orElse(_f) {
      return ok(this.value);
    }
    asyncAndThen(f) {
      return f(this.value);
    }
    // eslint-disable-next-line @typescript-eslint/no-explicit-any, @typescript-eslint/explicit-module-boundary-types
    asyncAndThrough(f) {
      return f(this.value).map(() => this.value);
    }
    asyncMap(f) {
      return ResultAsync.fromSafePromise(f(this.value));
    }
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    unwrapOr(_v) {
      return this.value;
    }
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    match(ok2, _err) {
      return ok2(this.value);
    }
    safeUnwrap() {
      let value = this.value;
      return (function* () {
        return value;
      })();
    }
    _unsafeUnwrap(_) {
      return this.value;
    }
    _unsafeUnwrapErr(config) {
      throw createNeverThrowError("Called `_unsafeUnwrapErr` on an Ok", this, config);
    }
    // eslint-disable-next-line @typescript-eslint/no-this-alias, require-yield
    *[Symbol.iterator]() {
      return this.value;
    }
  }, Err = class {
    constructor(error) {
      this.error = error;
    }
    isOk() {
      return !1;
    }
    isErr() {
      return !this.isOk();
    }
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    map(_f) {
      return err(this.error);
    }
    mapErr(f) {
      return err(f(this.error));
    }
    andThrough(_f) {
      return err(this.error);
    }
    andTee(_f) {
      return err(this.error);
    }
    orTee(f) {
      try {
        f(this.error);
      } catch {
      }
      return err(this.error);
    }
    // eslint-disable-next-line @typescript-eslint/no-explicit-any, @typescript-eslint/explicit-module-boundary-types
    andThen(_f) {
      return err(this.error);
    }
    // eslint-disable-next-line @typescript-eslint/no-explicit-any, @typescript-eslint/explicit-module-boundary-types
    orElse(f) {
      return f(this.error);
    }
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    asyncAndThen(_f) {
      return errAsync(this.error);
    }
    asyncAndThrough(_f) {
      return errAsync(this.error);
    }
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    asyncMap(_f) {
      return errAsync(this.error);
    }
    unwrapOr(v) {
      return v;
    }
    match(_ok, err2) {
      return err2(this.error);
    }
    safeUnwrap() {
      let error = this.error;
      return (function* () {
        throw yield err(error), new Error("Do not use this generator out of `safeTry`");
      })();
    }
    _unsafeUnwrap(config) {
      throw createNeverThrowError("Called `_unsafeUnwrap` on an Err", this, config);
    }
    _unsafeUnwrapErr(_) {
      return this.error;
    }
    *[Symbol.iterator]() {
      let self2 = this;
      return yield self2, self2;
    }
  }, fromThrowable = Result.fromThrowable;

  // poe1/src/parser/advanced-mod-desc.ts
  var SCOURGE_LINE = " (scourge)", ENCHANT_LINE = " (enchant)", IMPLICIT_LINE = " (implicit)", MOD_INFO_SEPARATOR_STRICT = "—", MOD_INFO_SEPARATOR_RELAXED = /\u2014|(?<=\))\s*-(?=\s)/, annotationCache;
  function annotationWords() {
    if (annotationCache?.key === CLIENT_STRINGS) return annotationCache.words;
    let words = [], add = (text, type, generation) => {
      text && words.push({ text, type, generation });
    };
    return add(CLIENT_STRINGS.CRAFTED_PREFIX, "crafted" /* Crafted */, "prefix"), add(CLIENT_STRINGS.CRAFTED_SUFFIX, "crafted" /* Crafted */, "suffix"), add(CLIENT_STRINGS.FRACTURED_PREFIX, "fractured" /* Fractured */, "prefix"), add(CLIENT_STRINGS.FRACTURED_SUFFIX, "fractured" /* Fractured */, "suffix"), add(CLIENT_STRINGS.CORRUPTED_IMPLICIT, "implicit" /* Implicit */, "corrupted"), add(CLIENT_STRINGS.VESTIGIAL_IMPLICIT, "implicit" /* Implicit */, "vestigial"), add(CLIENT_STRINGS.IMPLICIT_MODIFIER, "implicit" /* Implicit */), add(CLIENT_STRINGS.PREFIX_MODIFIER, void 0, "prefix"), add(CLIENT_STRINGS.SUFFIX_MODIFIER, void 0, "suffix"), add(CLIENT_STRINGS.FOULBORN_MODIFIER, void 0, "foulborn"), words.sort((a, b) => b.text.length - a.text.length), annotationCache = { key: CLIENT_STRINGS, words }, words;
  }
  function matchAnnotation(typeText) {
    let rest = typeText, type, generation;
    for (let word of annotationWords()) {
      let at = rest.indexOf(word.text);
      at !== -1 && (rest = rest.slice(0, at) + rest.slice(at + word.text.length), word.type !== void 0 && type === void 0 && (type = word.type), word.generation !== void 0 && generation === void 0 && (generation = word.generation));
    }
    if (!(rest.trim().length > 0))
      return { type: type ?? "explicit" /* Explicit */, generation };
  }
  function parseModInfoLine(line) {
    try {
      return parseModInfoLineWith(line, MOD_INFO_SEPARATOR_STRICT);
    } catch (strictError) {
      try {
        return parseModInfoLineWith(line, MOD_INFO_SEPARATOR_RELAXED);
      } catch {
        throw strictError;
      }
    }
  }
  function parseModInfoLineWith(line, separator) {
    let [modText, xText2, xText3] = line.slice(1, -1).split(separator).map((_) => _.trim()), type = "explicit" /* Explicit */, generation, name, tier, rank;
    if (CLIENT_STRINGS.EATER_IMPLICIT.test(modText) || CLIENT_STRINGS.EXARCH_IMPLICIT.test(modText)) {
      let match2 = modText.match(CLIENT_STRINGS.EATER_IMPLICIT) ?? modText.match(CLIENT_STRINGS.EXARCH_IMPLICIT);
      switch (type = "implicit" /* Implicit */, generation = "eldritch", match2.groups.rank) {
        case CLIENT_STRINGS.ELDRITCH_MOD_R1:
          rank = 1;
          break;
        case CLIENT_STRINGS.ELDRITCH_MOD_R2:
          rank = 2;
          break;
        case CLIENT_STRINGS.ELDRITCH_MOD_R3:
          rank = 3;
          break;
        case CLIENT_STRINGS.ELDRITCH_MOD_R4:
          rank = 4;
          break;
        case CLIENT_STRINGS.ELDRITCH_MOD_R5:
          rank = 5;
          break;
        case CLIENT_STRINGS.ELDRITCH_MOD_R6:
          rank = 6;
          break;
      }
    } else {
      let match2 = modText.match(CLIENT_STRINGS.MODIFIER_LINE);
      if (!match2)
        throw new Error("Invalid regex for mod info line");
      let role = matchAnnotation(match2.groups.type);
      role && (type = role.type, generation = role.generation), name = match2.groups.name ?? void 0, tier = Number(match2.groups.tier) || void 0, rank = Number(match2.groups.rank) || void 0;
    }
    let tags, rollIncr;
    {
      let incrText = xText3 !== void 0 ? xText3 : xText2 !== void 0 && CLIENT_STRINGS.MODIFIER_INCREASED.test(xText2) ? xText2 : void 0, tagsText = xText2 !== void 0 && incrText !== xText2 ? xText2 : void 0;
      tags = tagsText ? tagsText.split(/\s*[,，、]\s*/).filter((t2) => t2.length > 0) : [], rollIncr = incrText ? Number(CLIENT_STRINGS.MODIFIER_INCREASED.exec(incrText)[1]) : void 0;
    }
    return { type, generation, name, tier, rank, tags, rollIncr };
  }
  function isModInfoLine(line) {
    return line.startsWith("{") && line.endsWith("}");
  }
  function* groupLinesByMod(lines) {
    if (!lines.length || !isModInfoLine(lines[0]))
      return;
    let last;
    for (let line of lines)
      isModInfoLine(line) ? (last && (yield last), last = { modLine: line, statLines: [] }) : last.statLines.push(line);
    yield last;
  }
  function parseModType(lines) {
    let modType;
    if (lines.some((line) => line.endsWith(SCOURGE_LINE)))
      modType = "scourge" /* Scourge */, lines = removeLinesEnding(lines, SCOURGE_LINE);
    else if (lines.some((line) => line.endsWith(ENCHANT_LINE)))
      modType = "enchant" /* Enchant */, lines = removeLinesEnding(lines, ENCHANT_LINE);
    else if (lines.some((line) => line.endsWith(IMPLICIT_LINE)))
      modType = "implicit" /* Implicit */, lines = removeLinesEnding(lines, IMPLICIT_LINE);
    else
      throw new Error("Expected to be used only on lines that have modifier type");
    return { modType, lines };
  }
  function removeLinesEnding(lines, ending) {
    return lines.map(
      (line) => line.endsWith(ending) ? line.slice(0, -ending.length) : line
    );
  }
  var DIV_BY_100 = 2;
  function applyIncr(mod, parsed) {
    let { rollIncr } = mod, { roll } = parsed;
    return !rollIncr || !roll || roll.unscalable ? null : {
      stat: parsed.stat,
      translation: parsed.translation,
      roll: {
        unscalable: roll.unscalable,
        dp: roll.dp,
        value: incrRoll(roll.value, rollIncr, roll.dp ? DIV_BY_100 : 0),
        min: incrRoll(roll.min, rollIncr, roll.dp ? DIV_BY_100 : 0),
        max: incrRoll(roll.max, rollIncr, roll.dp ? DIV_BY_100 : 0)
      }
    };
  }
  function incrRoll(value, p, dp) {
    let res = value + value * p / 100, rounding = Math.pow(10, dp);
    return Math.trunc((res + Number.EPSILON) * rounding) / rounding;
  }

  // poe1/src/parser/modifiers.ts
  function sumStatsByModType(mods) {
    let out = [];
    for (let modA of mods)
      for (let statA of modA.stats) {
        if (out.some(
          (merged) => merged.stat.ref === statA.stat.ref && merged.type === modA.info.type
        ))
          continue;
        let sources = mods.reduce((filtered, modB) => {
          if (modB.info.type === modA.info.type) {
            let targetStat = modB.stats.find(
              (statB) => statB.stat.ref === statA.stat.ref
            );
            if (targetStat) {
              let roll = (applyIncr(modB.info, targetStat) ?? targetStat).roll;
              filtered.push({
                modifier: modB,
                stat: targetStat,
                contributes: roll && {
                  value: roll.value,
                  min: roll.min,
                  max: roll.max
                }
              });
            }
          }
          return filtered;
        }, []);
        out.push({ stat: statA.stat, type: modA.info.type, sources });
      }
    return out;
  }
  function statSourcesTotal(sources, mode = "sum") {
    if (sources.every((source2) => !source2.contributes))
      return;
    let fn = mode === "sum" ? (a, b) => a + b : (a, b) => Math.max(a, b);
    return sources.length === 1 ? sources[0].contributes : sources.reduce((sum, { contributes }) => (contributes = contributes ?? { value: 1, min: 1, max: 1 }, sum.value = fn(sum.value, contributes.value), sum.min = fn(sum.min, contributes.min), sum.max = fn(sum.max, contributes.max), sum), { value: 0, min: 0, max: 0 });
  }
  function translateStatWithRoll(calc, roll) {
    let all = calc.stat.matchers, matchers = [...all.filter((m) => !m.superseded), ...all.filter((m) => m.superseded)], translation;
    if (!roll)
      translation = matchers.find((m) => m.value == null) ?? matchers[0];
    else if (translation = matchers.find((m) => m.value === roll.value), translation || (translation = Math.sign(roll.min) === Math.sign(roll.max) ? matchers.find((m) => m.value == null && !!m.negate == roll.value < 0) : matchers.find((m) => m.value == null && !m.negate)), !translation && (translation = matchers.find((m) => m.value == null), !translation))
      throw new Error("never");
    let dp = roll ? calc.stat.dp || calc.sources.some((s2) => s2.stat.stat.ref === calc.stat.ref && s2.stat.roll?.dp) : void 0;
    return { string: translation.string, negate: translation.negate || !1, dp };
  }

  // poe1/src/parser/meta.ts
  var WEAPON_ONE_HANDED_MELEE = /* @__PURE__ */ new Set([
    "One-Handed Axe" /* OneHandedAxe */,
    "One-Handed Mace" /* OneHandedMace */,
    "One-Handed Sword" /* OneHandedSword */,
    "Claw" /* Claw */,
    "Dagger" /* Dagger */,
    "Rune Dagger" /* RuneDagger */,
    "Sceptre" /* Sceptre */
  ]), WEAPON_ONE_HANDED = /* @__PURE__ */ new Set([
    "Wand" /* Wand */,
    ...WEAPON_ONE_HANDED_MELEE
  ]), WEAPONE_TWO_HANDED_MELEE = /* @__PURE__ */ new Set([
    "Two-Handed Axe" /* TwoHandedAxe */,
    "Two-Handed Mace" /* TwoHandedMace */,
    "Two-Handed Sword" /* TwoHandedSword */,
    "Staff" /* Staff */,
    "Warstaff" /* Warstaff */
  ]), WEAPON = /* @__PURE__ */ new Set([
    "Fishing Rod" /* FishingRod */,
    "Bow" /* Bow */,
    ...WEAPON_ONE_HANDED,
    ...WEAPONE_TWO_HANDED_MELEE
  ]), ARMOUR = /* @__PURE__ */ new Set([
    "Body Armour" /* BodyArmour */,
    "Boots" /* Boots */,
    "Gloves" /* Gloves */,
    "Helmet" /* Helmet */,
    "Shield" /* Shield */
  ]), JEWELLERY = /* @__PURE__ */ new Set([
    "Amulet" /* Amulet */,
    "Belt" /* Belt */,
    "Ring" /* Ring */
  ]), HEIST_EQUIPMENT = /* @__PURE__ */ new Set([
    "Heist Tool" /* HeistTool */,
    "Heist Brooch" /* HeistBrooch */,
    "Heist Gear" /* HeistGear */,
    "Heist Cloak" /* HeistCloak */
  ]), MAGIC_ONLY_OR_UNIQUE_ITEM = /* @__PURE__ */ new Set([
    "Flask" /* Flask */,
    "Tincture" /* Tincture */,
    "Voidstone" /* Voidstone */,
    "Sanctum Relic" /* SanctumRelic */,
    "Charm" /* Charm */
  ]), CONSUMABLE_CRAFTABLE_ITEM = /* @__PURE__ */ new Set([
    "Map" /* Map */,
    "Heist Blueprint" /* HeistBlueprint */,
    "Heist Contract" /* HeistContract */,
    "Invitation" /* Invitation */,
    "Memory Line" /* MemoryLine */,
    "Expedition Logbook" /* ExpeditionLogbook */,
    "Chart" /* Chart */
  ]);

  // poe1/src/parser/stat-translations.ts
  var LOCALIZED_PAREN_LEFT = /^\s*(?:\(|（)/, LOCALIZED_PAREN_RIGHT = /(?:\)|）)\s*$/;
  function* linesToStatStrings(lines) {
    let notParsedLines = [], reminderString = !1;
    outer:
      for (let start = 0; start < lines.length; start += 1) {
        if (lines[start].match(LOCALIZED_PAREN_LEFT) && (reminderString = !0), reminderString && lines[start].match(LOCALIZED_PAREN_RIGHT)) {
          reminderString = !1;
          continue;
        }
        if (!reminderString) {
          for (let end = start; end < lines.length; end += 1) {
            let str2 = lines.slice(start, end + 1).join(`
`), unscalable = str2.endsWith(CLIENT_STRINGS.UNSCALABLE_VALUE);
            if (unscalable && (str2 = str2.slice(0, -CLIENT_STRINGS.UNSCALABLE_VALUE.length)), yield { string: str2, unscalable }) {
              start += end - start;
              continue outer;
            }
          }
          notParsedLines.push(lines[start]);
        }
      }
    return notParsedLines.filter((line) => line.length);
  }
  var PLACEHOLDER_MAP = [
    // 0 # -> max 0 #
    [[]],
    // 1 # -> max 1 #
    [[0], []],
    // 2 # -> max 2 #
    [[0, 1], [0], [1], []],
    // 3 # -> max 2 #
    [[0, 1, 2], [1, 2], [0, 2], [0, 1], [2], [1], [0]],
    // 4 # -> max 2 #
    [[0, 1, 2, 3], [1, 2, 3], [0, 2, 3], [0, 1, 3], [0, 1, 2], [2, 3], [1, 3], [1, 2], [0, 3], [0, 2], [0, 1]]
  ];
  function* _statPlaceholderGenerator(stat2) {
    let matches = [], withPlaceholders = stat2.replace(/\(\)/gm, "").replace(/(?<value>(?<!\d|\))[+-]?\d+(?:\.\d+)?)(?:\((?<min>.[^)-]*)(?:-(?<max>[^)]+))?\))?/gm, (_, roll, min, max) => {
      min != null && max == null && (max = min);
      let captured = {
        roll: Number(roll),
        rollStr: roll,
        decimal: roll.includes(".") || min?.includes(".") || max?.includes(".") || !1,
        bounds: { min: Number(min), max: Number(max) }
      };
      return matches.push(captured), Number.isNaN(captured.bounds.min) || Number.isNaN(captured.bounds.max) ? (captured.bounds = void 0, min != null ? `#(${min}-${max})` : "#") : "#";
    });
    if (matches.length < PLACEHOLDER_MAP.length)
      for (let replacements of PLACEHOLDER_MAP[matches.length]) {
        let idx = -1;
        yield {
          stat: withPlaceholders.replace(/#/gm, () => (idx += 1, replacements.includes(idx) ? matches[idx].rollStr : "#")),
          values: matches.filter((_, idx2) => !replacements.includes(idx2))
        };
      }
    yield { stat: stat2, values: [] };
  }
  function tryParseTranslation(stat2, modType, itemCategory) {
    for (let combination of _statPlaceholderGenerator(stat2.string)) {
      let found = findAndResolveTranslation({
        matchStr: combination.stat,
        modType,
        itemCategory,
        roll: combination.values.length === 1 ? combination.values[0].roll : void 0
      });
      if (!found || !(modType in found.stat.trade.ids))
        continue;
      let legacyStatRolls = !1;
      if (found.matcher.negate)
        for (let stat3 of combination.values)
          stat3.roll *= -1, stat3.bounds && (stat3.bounds.min *= -1, stat3.bounds.max *= -1);
      if (found.stat.ref === "# uses remaining") {
        let uses = combination.values[0];
        uses.bounds = {
          min: 1,
          max: uses.bounds?.max ?? uses.roll
        };
      }
      for (let stat3 of combination.values)
        stat3.bounds && (stat3.bounds.min > stat3.bounds.max && (stat3.bounds = {
          max: stat3.bounds.min,
          min: stat3.bounds.max
        }), stat3.roll > stat3.bounds.max && (stat3.bounds.max = stat3.roll, legacyStatRolls = !0), stat3.roll < stat3.bounds.min && (stat3.bounds.min = stat3.roll, legacyStatRolls = !0));
      return !combination.values.length && found.matcher.value && (combination.values = [{
        roll: found.matcher.value,
        decimal: !1,
        bounds: {
          min: found.matcher.value,
          max: found.matcher.value
        }
      }]), {
        stat: found.stat,
        translation: found.matcher,
        roll: combination.values.length ? {
          unscalable: stat2.unscalable,
          legacy: legacyStatRolls || void 0,
          dp: found.stat.dp || combination.values.some((stat3) => stat3.decimal),
          value: getRollOrMinmaxAvg(combination.values.map((stat3) => stat3.roll)),
          min: getRollOrMinmaxAvg(combination.values.map((stat3) => stat3.bounds?.min ?? stat3.roll)),
          max: getRollOrMinmaxAvg(combination.values.map((stat3) => stat3.bounds?.max ?? stat3.roll))
        } : void 0
      };
    }
  }
  function getRollOrMinmaxAvg(values) {
    return values.length === 2 ? (values[0] + values[1]) / 2 : values[0];
  }
  function findAndResolveTranslation(params) {
    let { matchStr } = params, statOrGroup = STAT_BY_MATCH_STR_V2(matchStr);
    if (!statOrGroup) return;
    let stat2;
    if ("stats" in statOrGroup ? stat2 = _resolveTranslation(statOrGroup, params) : stat2 = statOrGroup, stat2) {
      let matcher = stat2.matchers.find((m) => m.string === matchStr || m.advanced === matchStr);
      return matcher ? { stat: stat2, matcher } : void 0;
    }
  }
  function _resolveTranslation(statGroup, params) {
    let { resolve, stats } = statGroup, { matchStr, modType, itemCategory, roll } = params;
    if (resolve.strat === "select") {
      let idx = resolve.test.findIndex((expected) => expected !== null && testItemCategory(itemCategory ?? null, expected));
      return idx === -1 && (idx = resolve.test.indexOf(null)), idx !== -1 ? stats[idx] : void 0;
    }
    let onTradeStats = stats.filter((stat2) => modType in stat2.trade.ids);
    if (onTradeStats.length === 1) return onTradeStats[0];
    if (resolve.strat === "trivial-merge") {
      let withMatchStr = matchStr.length ? onTradeStats.filter((stat2) => stat2.matchers.some((m) => m.string === matchStr || m.advanced === matchStr)) : onTradeStats;
      if (!withMatchStr.length) return;
      let merged = withMatchStr[0];
      for (let stat2 of withMatchStr)
        merged !== stat2 && _mergeTradeIdsInto(merged, stat2);
      return merged;
    } else if (resolve.strat === "percent-merge") {
      let pctStat = stats[resolve.kind.indexOf("percent")], matcher = pctStat.matchers.find((m) => m.string === matchStr || m.advanced === matchStr);
      if (matcher !== void 0 && matcher.value === 100) {
        let otherStat = stats[resolve.kind.indexOf("value")], flag = otherStat.matchers.length === 1 && !otherStat.matchers[0].string.includes("#");
        return _mergeTradeIdsInto(pctStat, otherStat, flag ? "{empty_if_100}" : "{div_by_100}"), pctStat;
      }
      return stats.find((stat2) => stat2.matchers.some((m) => m.string === matchStr || m.advanced === matchStr));
    } else if (resolve.strat === "flag-merge") {
      let rollOrFixed = roll ?? stats.flatMap((stat2) => stat2.matchers).find((m) => (m.string === matchStr || m.advanced === matchStr) && m.value !== void 0)?.value;
      if (rollOrFixed === void 0) return;
      let valStat = stats[resolve.kind.indexOf("value")], flagStat = stats[resolve.kind.indexOf("flag")], flagRoll = flagStat.matchers[0].value;
      return rollOrFixed === flagRoll && _mergeTradeIdsInto(valStat, flagStat, "{empty}"), valStat;
    }
  }
  function _mergeTradeIdsInto(dest, source2, prefix) {
    for (let modType in source2.trade.ids) {
      let tradeId = source2.trade.ids[modType][0];
      prefix && (tradeId = prefix + tradeId), modType in dest.trade.ids ? dest.trade.ids[modType].includes(tradeId) || dest.trade.ids[modType].push(tradeId) : dest.trade.ids[modType] = [tradeId];
    }
  }
  function testItemCategory(actual, expected) {
    if (actual === null) return !1;
    switch (expected) {
      case "WEAPON":
        return WEAPON.has(actual);
      case "ARMOUR":
        return ARMOUR.has(actual);
      case "HEIST_EQUIPMENT":
        return HEIST_EQUIPMENT.has(actual);
      default:
        return expected === actual;
    }
  }

  // poe1/src/parser/magic-name.ts
  function substrings(name, separator) {
    let words = name.split(separator);
    return words.flatMap(
      (_, start) => Array(words.length - start).fill(void 0).map(
        (_2, idx) => words.slice(start, start + idx + 1).join(separator)
      )
    );
  }
  function magicBasetype(name) {
    let result = (name.includes(" ") ? [.../* @__PURE__ */ new Set([...substrings(name, " "), ...substrings(name, "")])] : substrings(name, "")).map((name2) => {
      let result2 = ITEM_BY_TRANSLATED("ITEM", name2);
      return { name: name2, found: result2 && result2[0].craftable };
    }).filter((res) => res.found).sort((a, b) => b.name.length - a.name.length);
    return result.length ? result[0].name : void 0;
  }

  // poe1/src/parser/calc-q20.ts
  var QUALITY_STATS = {
    ARMOUR: {
      flat: [stat("+# to Armour")],
      incr: [
        stat("#% increased Armour"),
        stat("#% increased Armour and Energy Shield"),
        stat("#% increased Armour and Evasion"),
        stat("#% increased Armour, Evasion and Energy Shield")
      ]
    },
    EVASION: {
      flat: [stat("+# to Evasion Rating")],
      incr: [
        stat("#% increased Evasion Rating"),
        stat("#% increased Armour and Evasion"),
        stat("#% increased Evasion and Energy Shield"),
        stat("#% increased Armour, Evasion and Energy Shield")
      ]
    },
    ENERGY_SHIELD: {
      flat: [stat("+# to maximum Energy Shield")],
      incr: [
        stat("#% increased Energy Shield"),
        stat("#% increased Armour and Energy Shield"),
        stat("#% increased Evasion and Energy Shield"),
        stat("#% increased Armour, Evasion and Energy Shield")
      ]
    },
    WARD: {
      flat: [stat("+# to Ward")],
      incr: [
        stat("#% increased Ward")
      ]
    },
    PHYSICAL_DAMAGE: {
      flat: [stat("Adds # to # Physical Damage")],
      incr: [
        stat("#% increased Physical Damage")
      ]
    }
  };
  function propAt20Quality(total, statRefs, bounds, item) {
    let { incr, flat, sources } = calcPropBase(statRefs, item), base = calcFlat(total, incr.value, item.quality) - flat.value, [baseMin, baseMax] = bounds ?? [base, base], quality = Math.max(20, item.quality ?? 0);
    return {
      roll: Number.isNaN(base) ? { value: 0, min: 0, max: 0 } : {
        value: calcIncreased(base + flat.value, incr.value, quality),
        min: calcIncreased(baseMin + flat.min, incr.min, quality),
        max: calcIncreased(baseMax + flat.max, incr.max, quality)
      },
      sources: sources.map((source2) => ({ ...source2, contributes: void 0 }))
    };
  }
  function calcPropBounds(total, statRefs, item) {
    let { incr, flat, sources } = calcPropBase(statRefs, item), base = calcFlat(total, incr.value) - flat.value;
    return {
      roll: {
        value: calcIncreased(base + flat.value, incr.value),
        min: calcIncreased(base + flat.min, incr.min),
        max: calcIncreased(base + flat.max, incr.max)
      },
      sources: statRefs.incr.length && statRefs.flat.length ? sources.map((source2) => ({ ...source2, contributes: void 0 })) : statRefs.incr.length ? sources.map((source2) => ({
        ...source2,
        contributes: {
          value: base * source2.contributes.value / 100,
          min: base * source2.contributes.min / 100,
          max: base * source2.contributes.max / 100
        }
      })) : sources
    };
  }
  function calcPropPercentile(total, bounds, statRefs, item) {
    let { incr, flat } = calcPropBase(statRefs, item), roll = calcFlat(total, incr.value, item.quality ?? 0) - flat.value, [min, max] = bounds, result = Math.round((roll - min) / (max - min) * 100);
    return Math.min(Math.max(result, 0), 100);
  }
  function calcDefenceBase(total, statRefs, item) {
    let { incr, flat } = calcPropBase(statRefs, item);
    return calcFlat(total, incr.value, item.quality ?? 0) - flat.value;
  }
  function calcPropBase(statRefs, item) {
    let incr = { value: 0, min: 0, max: 0 }, flat = { value: 0, min: 0, max: 0 }, sources = [];
    for (let calc of item.statsByType) {
      let total;
      if (statRefs.flat.includes(calc.stat.ref))
        total = flat;
      else if (statRefs.incr.includes(calc.stat.ref))
        total = incr;
      else
        continue;
      let roll = statSourcesTotal(calc.sources);
      total.value += roll.value, total.min += roll.min, total.max += roll.max, sources.push(...calc.sources);
    }
    return { incr, flat, sources };
  }
  function calcFlat(total, incrPct, morePct = 0) {
    return total / (1 + morePct / 100) / (1 + incrPct / 100);
  }
  function calcIncreased(flat, incrPct, morePct = 0) {
    return flat * (1 + incrPct / 100) * (1 + morePct / 100);
  }

  // poe1/src/parser/Parser.ts
  var parsers = [
    parseUnidentified,
    { virtual: parseSuperior },
    { virtual: parseFoulborn },
    { virtual: parseVisceraTier },
    { virtual: parseVestigial },
    parseSynthesised,
    parseCategoryByHelpText,
    { virtual: parseMapTier },
    { virtual: normalizeName },
    { virtual: findInDatabase },
    // -----------
    parseItemLevel,
    parseTalismanTier,
    parseGem,
    parseVaalGem,
    parseArmour,
    parseWeapon,
    parseAccessory,
    parseFlask,
    parseTincture,
    parseStackSize,
    parseCorrupted,
    parseImbuedGem,
    parseFoil,
    parseInfluence,
    parseMap,
    parseSockets,
    parseHeistContract,
    parseHeistBlueprint,
    parseChart,
    parseUltimatum,
    parseAreaLevel,
    parseAtzoatlRooms,
    parseMirroredTablet,
    parseFilledCoffin,
    parseBloodFilledVessel,
    // 怪物清單那一段
    parseBloodFilledVessel,
    // 固定加成說明那一段
    parseMirrored,
    parseSplit,
    parseSentinelCharge,
    parseScryingOrb,
    parseMercenary,
    parseLogbookArea,
    parseLogbookArea,
    parseLogbookArea,
    parseMercenaryGems,
    parseMercenaryGems,
    parseMercenaryGems,
    parseMercenaryGems,
    parseMercenaryGems,
    parseMercenaryGems,
    parseModifiers,
    // enchant
    parseModifiers,
    // scourge
    parseModifiers,
    // implicit
    parseModifiers,
    // explicit
    { leftovers: parseUnannotatedModifiers },
    { virtual: transformToLegacyModifiers },
    { virtual: parseFractured },
    { virtual: pickCorrectVariant },
    { virtual: calcDisenchantDust },
    { virtual: calcBasePercentile }
  ], VALUE_AUGMENTED = " (augmented)";
  function parseClipboard(clipboard) {
    try {
      let sections = itemTextToSections(normalizeLabelPunctuation(clipboard.replace(/​/g, "")));
      sections[0][2] === CLIENT_STRINGS.CANNOT_USE_ITEM && (sections[0].pop(), sections[1].unshift(...sections[0]), sections.shift());
      let parsed = parseNamePlate(sections[0]);
      if (!parsed.isOk()) return parsed;
      sections.shift(), parsed.value.rawText = clipboard;
      for (let parser of parsers) {
        if (typeof parser == "object" && "leftovers" in parser) {
          parser.leftovers(sections, parsed.value);
          continue;
        }
        if (typeof parser == "object") {
          let error = parser.virtual(parsed.value);
          if (error) return error;
          continue;
        }
        for (let section of sections) {
          parseEldritchItem(section);
          let result = parser(section, parsed.value);
          if (result === "SECTION_PARSED") {
            sections = sections.filter((s2) => s2 !== section);
            break;
          } else if (result === "PARSER_SKIPPED")
            break;
        }
      }
      return Object.freeze(parsed);
    } catch (e) {
      let detail = e instanceof Error ? `${e.name}: ${e.message}` : String(e);
      return err(`item.parse_error: ${detail}`);
    }
  }
  function normalizeLabelPunctuation(text) {
    let dict = CLIENT_STRINGS, variants = [];
    for (let key of Object.keys(dict)) {
      let value = dict[key];
      typeof value == "string" && value.endsWith(": ") && variants.push([value.slice(0, -2) + "：", value]);
    }
    return variants.length === 0 ? text : (variants.sort((a, b) => b[0].length - a[0].length), text.split(`
`).map((line) => {
      for (let [fullwidth, canonical] of variants)
        if (line.startsWith(fullwidth))
          return canonical + line.slice(fullwidth.length);
      return line;
    }).join(`
`));
  }
  var SECTION_SEPARATOR = /^-{3,}$/;
  function itemTextToSections(text) {
    let lines = text.split(/\r?\n/);
    lines[lines.length - 1] === "" && lines.pop();
    let sections = [[]];
    return lines.reduce((section, line) => {
      if (SECTION_SEPARATOR.test(line)) {
        let section2 = [];
        return sections.push(section2), section2;
      } else
        return section.push(line), section;
    }, sections[0]), sections.map(trimBlankEdges).filter((section) => section.length);
  }
  function trimBlankEdges(section) {
    let start = 0, end = section.length;
    for (; start < end && section[start].trim() === ""; ) start += 1;
    for (; end > start && section[end - 1].trim() === ""; ) end -= 1;
    return section.slice(start, end);
  }
  function normalizeName(item) {
    if (item.rarity === "Magic" /* Magic */) {
      let baseType = magicBasetype(item.name);
      baseType && (item.name = baseType);
    }
    item.category === "Metamorph Sample" /* MetamorphSample */ && (CLIENT_STRINGS.METAMORPH_BRAIN.test(item.name) ? item.name = "Metamorph Brain" : CLIENT_STRINGS.METAMORPH_EYE.test(item.name) ? item.name = "Metamorph Eye" : CLIENT_STRINGS.METAMORPH_LUNG.test(item.name) ? item.name = "Metamorph Lung" : CLIENT_STRINGS.METAMORPH_HEART.test(item.name) ? item.name = "Metamorph Heart" : CLIENT_STRINGS.METAMORPH_LIVER.test(item.name) && (item.name = "Metamorph Liver"));
  }
  function findInDatabase(item) {
    let info;
    if (item.category === "Divination Card" /* DivinationCard */ ? info = ITEM_BY_TRANSLATED("DIVINATION_CARD", item.name) : item.category === "Captured Beast" /* CapturedBeast */ ? info = ITEM_BY_TRANSLATED("CAPTURED_BEAST", item.baseType ?? item.name) : item.category === "Gem" /* Gem */ ? info = ITEM_BY_TRANSLATED("GEM", item.name) : item.category === "Metamorph Sample" /* MetamorphSample */ ? info = ITEM_BY_TRANSLATED("ITEM", item.name) : item.category === "Voidstone" /* Voidstone */ ? info = ITEM_BY_REF("ITEM", "Charged Compass") : item.rarity === "Unique" /* Unique */ && !item.isUnidentified ? info = ITEM_BY_TRANSLATED("UNIQUE", item.name) : info = ITEM_BY_TRANSLATED("ITEM", item.baseType ?? item.name), !info?.length)
      return err("item.unknown");
    if (info[0].unique) {
      let baseTypes = ITEM_BY_TRANSLATED("ITEM", item.baseType);
      if (!baseTypes?.length) return err("item.unknown");
      let baseTypeRefs = new Set(baseTypes.map((base) => base.refName)), matched = info.filter((candidate) => baseTypeRefs.has(candidate.unique.base));
      if (!matched.length) return err("item.unknown");
      info = matched;
    }
    item.infoVariants = info, item.info = info[0], item.category || (item.info.craftable ? item.category = item.info.craftable.category : item.info.unique && (item.category = ITEM_BY_REF(
      "ITEM",
      item.info.unique.base
    )[0].craftable.category));
  }
  function parseMapTier(item) {
    let execResult = CLIENT_STRINGS.MAP_TIER.exec(item.baseType || item.name);
    execResult && (item.mapTier = Number(execResult[1]), item.baseType ? item.baseType = item.baseType.replace(execResult[0], "") : item.name = item.name.replace(execResult[0], ""));
  }
  function parseAreaPropNested(line, item) {
    return line.startsWith(CLIENT_STRINGS.MAP_ITEM_QUANTITY) ? (item.areaItemQuantity = parseInt(line.slice(CLIENT_STRINGS.MAP_ITEM_QUANTITY.length), 10), !0) : line.startsWith(CLIENT_STRINGS.MAP_ATLAS_DROPS) ? (item.areaAtlasDrops = parseInt(line.slice(CLIENT_STRINGS.MAP_ATLAS_DROPS.length), 10), !0) : line.startsWith(CLIENT_STRINGS.MAP_ITEM_RARITY) ? (item.areaItemRarity = parseInt(line.slice(CLIENT_STRINGS.MAP_ITEM_RARITY.length), 10), !0) : line.startsWith(CLIENT_STRINGS.MAP_MONSTER_PACK_SIZE) ? (item.areaPackSize = parseInt(line.slice(CLIENT_STRINGS.MAP_MONSTER_PACK_SIZE.length), 10), !0) : !1;
  }
  function parseMap(section, item) {
    if (item.category !== "Map" /* Map */) return "PARSER_SKIPPED";
    let isParsed = "SECTION_SKIPPED";
    for (let line of section)
      if (parseAreaPropNested(line, item))
        isParsed = "SECTION_PARSED";
      else if (line.startsWith(CLIENT_STRINGS.MAP_MORE_MAPS))
        item.mapMoreMaps = parseInt(line.slice(CLIENT_STRINGS.MAP_MORE_MAPS.length), 10), isParsed = "SECTION_PARSED";
      else if (line.startsWith(CLIENT_STRINGS.MAP_MORE_SCARABS))
        item.mapMoreScarabs = parseInt(line.slice(CLIENT_STRINGS.MAP_MORE_SCARABS.length), 10), isParsed = "SECTION_PARSED";
      else if (line.startsWith(CLIENT_STRINGS.MAP_MORE_THREADS))
        item.mapMoreScarabs = parseInt(line.slice(CLIENT_STRINGS.MAP_MORE_THREADS.length), 10), isParsed = "SECTION_PARSED";
      else if (line.startsWith(CLIENT_STRINGS.MAP_MORE_CURRENCY))
        item.mapMoreCurrency = parseInt(line.slice(CLIENT_STRINGS.MAP_MORE_CURRENCY.length), 10), isParsed = "SECTION_PARSED";
      else if (line.startsWith(CLIENT_STRINGS.MAP_MORE_DIVINATION_CARDS))
        item.mapMoreDivCards = parseInt(line.slice(CLIENT_STRINGS.MAP_MORE_DIVINATION_CARDS.length), 10), isParsed = "SECTION_PARSED";
      else if (line.startsWith(CLIENT_STRINGS.MAP_AREA)) {
        let areaName = section[0].slice(CLIENT_STRINGS.MAP_AREA.length), areaInfo = ITEM_BY_TRANSLATED("AREA", areaName);
        if (!areaInfo) throw new Error("Unknown Area name.");
        item.mapArea = areaInfo[0], isParsed = "SECTION_PARSED";
      } else if (CLIENT_STRINGS.MAP_COMPLETION_REWARD.test(line)) {
        let rewardName = CLIENT_STRINGS.MAP_COMPLETION_REWARD.exec(line)[1], rewardInfo = ITEM_BY_TRANSLATED("UNIQUE", rewardName);
        if (!rewardInfo) throw new Error("Unknown Unique Item.");
        item.mapCompletionReward = rewardInfo[0], isParsed = "SECTION_PARSED";
      }
    return isParsed;
  }
  function parseFractured(item) {
    item.newMods.some((mod) => mod.info.type === "fractured" /* Fractured */) && (item.isFractured = !0);
  }
  function pickCorrectVariant(item) {
    if (item.info = _pickCorrectVariant(item.infoVariants, item) ?? item.infoVariants[0], item.info.unique) {
      let baseVariants = ITEM_BY_REF("ITEM", item.info.unique.base);
      if (item.baseType) {
        let sameName = baseVariants.filter((variant) => variant.name === item.baseType);
        sameName.length && (baseVariants = sameName);
      }
      item.uniqueBase = _pickCorrectVariant(baseVariants, item) ?? baseVariants[0];
    }
  }
  var DEFENCES = [
    ["armourAR", "ar", QUALITY_STATS.ARMOUR],
    ["armourEV", "ev", QUALITY_STATS.EVASION],
    ["armourES", "es", QUALITY_STATS.ENERGY_SHIELD]
  ];
  function pickByDefenceBase(variants, item) {
    let present = DEFENCES.filter(([prop]) => item[prop]);
    if (!present.length) return;
    let best, bestDist = 1 / 0;
    for (let variant of variants) {
      let a = variant.armour;
      if (!a || present.some(([, key]) => !a[key])) continue;
      let dist = 0;
      for (let [prop, key, refs] of present) {
        let [min, max] = a[key], base = calcDefenceBase(item[prop], refs, item);
        dist += Math.max(0, min - 1 - base, base - (max + 1));
      }
      dist < bestDist && (best = variant, bestDist = dist);
    }
    return best;
  }
  function _pickCorrectVariant(variants, item) {
    if (variants.length <= 1) return variants[0];
    for (let variant of variants) {
      if (!variant.disc) return pickByDefenceBase(variants, item);
      let cond = variant.disc;
      if (!(cond.propAR && !item.armourAR) && !(cond.propEV && !item.armourEV) && !(cond.propES && !item.armourES) && !(cond.mapTier && (!item.mapTier || cond.mapTier === "W" && !(item.mapTier <= 5) || cond.mapTier === "Y" && !(item.mapTier >= 6 && item.mapTier <= 10) || cond.mapTier === "R" && !(item.mapTier >= 11))) && !(cond.hasImplicit && !item.statsByType.some((calc) => calc.type === "implicit" /* Implicit */ && calc.stat.ref === cond.hasImplicit.ref)) && !(cond.hasExplicit && !item.statsByType.some((calc) => calc.type === "explicit" /* Explicit */ && calc.stat.ref === cond.hasExplicit.ref)) && !(cond.sectionText && !item.rawText.includes(cond.sectionText)))
        return variant;
    }
  }
  function parseNamePlate(section) {
    let line = section.shift();
    if (!line?.startsWith(CLIENT_STRINGS.ITEM_CLASS))
      return err("item.parse_error");
    line = section.shift();
    let rarityText;
    line?.startsWith(CLIENT_STRINGS.RARITY) && (rarityText = line.slice(CLIENT_STRINGS.RARITY.length), line = section.shift());
    let name;
    if (line != null)
      name = markupConditionParser(line);
    else
      return err("item.parse_error");
    line = section.shift();
    let baseType = line && markupConditionParser(line), item = {
      rarity: void 0,
      category: void 0,
      name,
      baseType,
      isUnidentified: !1,
      isCorrupted: !1,
      newMods: [],
      statsByType: [],
      unknownModifiers: [],
      influences: [],
      info: void 0,
      infoVariants: void 0,
      rawText: void 0
    };
    switch (rarityText) {
      case CLIENT_STRINGS.RARITY_CURRENCY:
        item.category = "Currency" /* Currency */;
        break;
      case CLIENT_STRINGS.RARITY_DIVCARD:
        item.category = "Divination Card" /* DivinationCard */;
        break;
      case CLIENT_STRINGS.RARITY_GEM:
        item.category = "Gem" /* Gem */;
        break;
      case CLIENT_STRINGS.RARITY_NORMAL:
      case CLIENT_STRINGS.RARITY_QUEST:
        item.rarity = "Normal" /* Normal */;
        break;
      case CLIENT_STRINGS.RARITY_MAGIC:
        item.rarity = "Magic" /* Magic */;
        break;
      case CLIENT_STRINGS.RARITY_RARE:
        item.rarity = "Rare" /* Rare */;
        break;
      case CLIENT_STRINGS.RARITY_UNIQUE:
        item.rarity = "Unique" /* Unique */;
        break;
    }
    return ok(item);
  }
  function parseInfluence(section, item) {
    if (section.length <= 2) {
      let countBefore = item.influences.length;
      for (let line of section)
        switch (line) {
          case CLIENT_STRINGS.INFLUENCE_CRUSADER:
            item.influences.push("Crusader" /* Crusader */);
            break;
          case CLIENT_STRINGS.INFLUENCE_ELDER:
            item.influences.push("Elder" /* Elder */);
            break;
          case CLIENT_STRINGS.INFLUENCE_SHAPER:
            item.influences.push("Shaper" /* Shaper */);
            break;
          case CLIENT_STRINGS.INFLUENCE_HUNTER:
            item.influences.push("Hunter" /* Hunter */);
            break;
          case CLIENT_STRINGS.INFLUENCE_REDEEMER:
            item.influences.push("Redeemer" /* Redeemer */);
            break;
          case CLIENT_STRINGS.INFLUENCE_WARLORD:
            item.influences.push("Warlord" /* Warlord */);
            break;
        }
      if (countBefore < item.influences.length)
        return "SECTION_PARSED";
    }
    return "SECTION_SKIPPED";
  }
  function parseCorrupted(section, item) {
    return section[0] === CLIENT_STRINGS.CORRUPTED || section[0] === CLIENT_STRINGS.CORRUPTED_TWICE ? (item.isCorrupted = !0, "SECTION_PARSED") : section[0] === CLIENT_STRINGS.UNMODIFIABLE ? (item.isCorrupted = !0, item.isUnmodifiable = !0, "SECTION_PARSED") : "SECTION_SKIPPED";
  }
  function parseFoil(section, item) {
    return item.rarity !== "Unique" /* Unique */ ? "PARSER_SKIPPED" : section[0] === CLIENT_STRINGS.FOIL_UNIQUE ? (item.isFoil = !0, "SECTION_PARSED") : "SECTION_SKIPPED";
  }
  function parseUnidentified(section, item) {
    return section[0] === CLIENT_STRINGS.UNIDENTIFIED ? (item.isUnidentified = !0, "SECTION_PARSED") : "SECTION_SKIPPED";
  }
  function parseItemLevel(section, item) {
    let prefix = CLIENT_STRINGS.ITEM_LEVEL;
    item.info.refName === "Filled Coffin" && (prefix = CLIENT_STRINGS.CORPSE_LEVEL);
    for (let line of section)
      if (line.startsWith(prefix))
        return item.itemLevel = Number(line.slice(prefix.length)), "SECTION_PARSED";
    return "SECTION_SKIPPED";
  }
  function parseTalismanTier(section, item) {
    return section[0].startsWith(CLIENT_STRINGS.TALISMAN_TIER) ? (item.talismanTier = Number(section[0].slice(CLIENT_STRINGS.TALISMAN_TIER.length)), "SECTION_PARSED") : "SECTION_SKIPPED";
  }
  function parseVaalGem(section, item) {
    if (item.category !== "Gem" /* Gem */) return "PARSER_SKIPPED";
    if (section.length === 1) {
      let gemInfo = ITEM_BY_TRANSLATED("GEM", section[0]);
      if (gemInfo)
        return item.vaalGem = gemInfo[0], "SECTION_PARSED";
    }
    return "SECTION_SKIPPED";
  }
  function parseGem(section, item) {
    return item.category !== "Gem" /* Gem */ ? "PARSER_SKIPPED" : section[1]?.startsWith(CLIENT_STRINGS.GEM_LEVEL) ? (item.gemLevel = parseInt(section[1].slice(CLIENT_STRINGS.GEM_LEVEL.length), 10), parseQualityNested(section, item), "SECTION_PARSED") : "SECTION_SKIPPED";
  }
  function parseImbuedGem(section, item) {
    if (item.category !== "Gem" /* Gem */) return "PARSER_SKIPPED";
    if (section.length === 1) {
      let support = STAT_BY_MATCH_STR(section[0]);
      return support ? (item.newMods.push({
        info: { tags: [], type: "imbued" /* Imbued */ },
        stats: [{
          stat: support.stat,
          translation: support.matcher
        }]
      }), item.imbuedGem = !0, "SECTION_PARSED") : "SECTION_SKIPPED";
    }
    return "SECTION_SKIPPED";
  }
  function parseStackSize(section, item) {
    if (item.rarity !== "Normal" /* Normal */ && item.category !== "Currency" /* Currency */ && item.category !== "Divination Card" /* DivinationCard */)
      return "PARSER_SKIPPED";
    if (section[0].startsWith(CLIENT_STRINGS.STACK_SIZE)) {
      let [value, max] = section[0].slice(CLIENT_STRINGS.STACK_SIZE.length).replace(/[^\d/]/g, "").split("/").map(Number);
      return item.stackSize = { value, max }, "SECTION_PARSED";
    }
    return "SECTION_SKIPPED";
  }
  function parseSockets(section, item) {
    if (section[0].startsWith(CLIENT_STRINGS.SOCKETS)) {
      let sockets = section[0].slice(CLIENT_STRINGS.SOCKETS.length).trimEnd();
      return item.sockets = {
        white: sockets.split("W").length - 1,
        linked: void 0
      }, sockets = sockets.replace(/[^ -]/g, "#"), sockets === "#-#-#-#-#-#" ? item.sockets.linked = 6 : (sockets === "# #-#-#-#-#" || sockets === "#-#-#-#-# #" || sockets === "#-#-#-#-#") && (item.sockets.linked = 5), "SECTION_PARSED";
    }
    return "SECTION_SKIPPED";
  }
  function parseQualityNested(section, item) {
    for (let line of section)
      if (line.startsWith(CLIENT_STRINGS.QUALITY))
        return item.quality = parseInt(line.slice(CLIENT_STRINGS.QUALITY.length), 10), !0;
    return !1;
  }
  function parseMemoryStrandsNested(section, item) {
    for (let line of section)
      if (line.startsWith(CLIENT_STRINGS.MEMORY_STRANDS))
        return item.memoryStrands = parseInt(line.slice(CLIENT_STRINGS.MEMORY_STRANDS.length), 10), !0;
    return !1;
  }
  function parseArmour(section, item) {
    let isParsed = "SECTION_SKIPPED";
    for (let line of section) {
      if (line.startsWith(CLIENT_STRINGS.ARMOUR)) {
        item.armourAR = parseInt(line.slice(CLIENT_STRINGS.ARMOUR.length), 10), isParsed = "SECTION_PARSED";
        continue;
      }
      if (line.startsWith(CLIENT_STRINGS.EVASION)) {
        item.armourEV = parseInt(line.slice(CLIENT_STRINGS.EVASION.length), 10), isParsed = "SECTION_PARSED";
        continue;
      }
      if (line.startsWith(CLIENT_STRINGS.ENERGY_SHIELD)) {
        item.armourES = parseInt(line.slice(CLIENT_STRINGS.ENERGY_SHIELD.length), 10), isParsed = "SECTION_PARSED";
        continue;
      }
      if (line.startsWith(CLIENT_STRINGS.TAG_WARD)) {
        item.armourWARD = parseInt(line.slice(CLIENT_STRINGS.TAG_WARD.length), 10), isParsed = "SECTION_PARSED";
        continue;
      }
      if (line.startsWith(CLIENT_STRINGS.BLOCK_CHANCE)) {
        item.armourBLOCK = parseInt(line.slice(CLIENT_STRINGS.BLOCK_CHANCE.length), 10), isParsed = "SECTION_PARSED";
        continue;
      }
    }
    return isParsed === "SECTION_PARSED" && (parseQualityNested(section, item), parseMemoryStrandsNested(section, item)), isParsed;
  }
  function parseWeapon(section, item) {
    let isParsed = "SECTION_SKIPPED";
    for (let line of section) {
      if (line.startsWith(CLIENT_STRINGS.CRIT_CHANCE)) {
        item.weaponCRIT = parseFloat(line.slice(CLIENT_STRINGS.CRIT_CHANCE.length)), isParsed = "SECTION_PARSED";
        continue;
      }
      if (line.startsWith(CLIENT_STRINGS.ATTACK_SPEED)) {
        item.weaponAS = parseFloat(line.slice(CLIENT_STRINGS.ATTACK_SPEED.length)), isParsed = "SECTION_PARSED";
        continue;
      }
      if (line.startsWith(CLIENT_STRINGS.PHYSICAL_DAMAGE)) {
        item.weaponPHYSICAL = getRollOrMinmaxAvg(
          line.slice(CLIENT_STRINGS.PHYSICAL_DAMAGE.length).split("-").map((str2) => parseInt(str2, 10))
        ), isParsed = "SECTION_PARSED";
        continue;
      }
      if (line.startsWith(CLIENT_STRINGS.ELEMENTAL_DAMAGE)) {
        item.weaponELEMENTAL = line.slice(CLIENT_STRINGS.ELEMENTAL_DAMAGE.length).split(", ").map((element) => getRollOrMinmaxAvg(element.split("-").map((str2) => parseInt(str2, 10)))).reduce((sum, x) => sum + x, 0), isParsed = "SECTION_PARSED";
        continue;
      }
    }
    return isParsed === "SECTION_PARSED" && (parseQualityNested(section, item), parseMemoryStrandsNested(section, item)), isParsed;
  }
  function parseAccessory(section, item) {
    if (!JEWELLERY.has(item.category) && item.category !== "Quiver" /* Quiver */) return "PARSER_SKIPPED";
    let isParsed = "SECTION_SKIPPED";
    for (let line of section)
      if (line.endsWith(VALUE_AUGMENTED)) {
        let found = tryParseTranslation({ string: line.slice(0, -VALUE_AUGMENTED.length), unscalable: !0 }, "pseudo" /* Pseudo */, void 0);
        found && found.stat.jewelleryQuality && (item.quality = found.roll.value, item.newMods.push({
          info: { tags: [], type: "pseudo" /* Pseudo */ },
          stats: [found]
        }), isParsed = "SECTION_PARSED");
      }
    return parseMemoryStrandsNested(section, item) && (isParsed = "SECTION_PARSED"), isParsed;
  }
  function parseLogbookArea(section, item) {
    if (item.info.refName !== "Expedition Logbook") return "PARSER_SKIPPED";
    if (section.length < 3) return "SECTION_SKIPPED";
    let faction = STAT_BY_MATCH_STR(section[1]);
    if (!faction || !faction.stat.ref.startsWith("Has Logbook Faction:")) return "SECTION_SKIPPED";
    let areaMods = [{
      info: { tags: [], type: "pseudo" /* Pseudo */ },
      stats: [{
        stat: faction.stat,
        translation: faction.matcher
      }]
    }], { modType, lines } = parseModType(section.slice(2));
    for (let line of lines) {
      let found = STAT_BY_MATCH_STR(line);
      found && found.stat.better === 0 /* NotComparable */ && areaMods.push({
        info: { tags: [], type: modType },
        stats: [{
          stat: found.stat,
          translation: found.matcher
        }]
      });
    }
    return item.logbookAreaMods ? item.logbookAreaMods.push(areaMods) : item.logbookAreaMods = [areaMods], "SECTION_PARSED";
  }
  function parseMercenary(section, item) {
    if (item.info.refName !== "Mercenary Warrant") return "PARSER_SKIPPED";
    for (let line of section)
      if (line.startsWith(CLIENT_STRINGS.MERCENARY_LEVEL))
        item.itemLevel = Number(line.slice(CLIENT_STRINGS.MERCENARY_LEVEL.length));
      else if (line.startsWith(CLIENT_STRINGS.MERCENARY_BUILD)) {
        let buildInfo = ITEM_BY_TRANSLATED("MERCENARY_BUILD", line.slice(CLIENT_STRINGS.MERCENARY_BUILD.length));
        if (!buildInfo) throw new Error("Unknown Mercenary Build.");
        typeof buildInfo[0].mercenaryBuild == "string" && (buildInfo = ITEM_BY_REF("MERCENARY_BUILD", buildInfo[0].mercenaryBuild)), item.mercenaryBuild = buildInfo[0];
      }
    return item.mercenaryBuild ? "SECTION_PARSED" : "SECTION_SKIPPED";
  }
  var MERCENARY_TIER = /\((?:階層|Tier)[:：]\s*\d+\)$/;
  function parseMercenaryGems(section, item) {
    if (item.info.refName !== "Mercenary Warrant") return "PARSER_SKIPPED";
    let skill = tryParseTranslation({ string: section[0], unscalable: !0 }, "pseudo" /* Pseudo */, "Mercenary Warrant" /* MercenaryWarrant */);
    if (!skill) {
      if (item.rawText.indexOf(CLIENT_STRINGS.MERCENARY_BUILD) < item.rawText.indexOf(section[0]) && (section.length === 1 || section.slice(1).some((line) => MERCENARY_TIER.test(line)))) {
        for (let line of section)
          item.unknownModifiers.push({ text: line === section[0] ? line : `${line} [${section[0]}]`, type: "pseudo" /* Pseudo */ });
        return "SECTION_PARSED";
      }
      return "SECTION_SKIPPED";
    }
    let group = [skill];
    for (let line of section.slice(1)) {
      let support = tryParseTranslation({ string: line, unscalable: !0 }, "pseudo" /* Pseudo */, "Mercenary Warrant" /* MercenaryWarrant */);
      support && group.push(support), (!support || support.stat.mercenary.syntheticFamily && support.stat.mercenary.tier !== 3) && item.unknownModifiers.push({
        text: `${line} [${section[0]}]`,
        type: "pseudo" /* Pseudo */
      });
    }
    return item.mercenarySkills || (item.mercenarySkills = []), item.mercenarySkills.push(group), "SECTION_PARSED";
  }
  function parseModifiers(section, item) {
    if (item.rarity !== "Normal" /* Normal */ && item.rarity !== "Magic" /* Magic */ && item.rarity !== "Rare" /* Rare */ && item.rarity !== "Unique" /* Unique */) {
      if (item.category !== void 0) return "PARSER_SKIPPED";
      if (!section.some(isModInfoLine)) return "SECTION_SKIPPED";
    }
    let recognizedLine = section.find(
      (line) => line.endsWith(ENCHANT_LINE) || line.endsWith(SCOURGE_LINE) || isModInfoLine(line)
    );
    if (!recognizedLine)
      return "SECTION_SKIPPED";
    if (isModInfoLine(recognizedLine))
      for (let { modLine, statLines } of groupLinesByMod(section)) {
        let modInfo = parseModInfoLine(modLine);
        (statLines[0] === CLIENT_STRINGS.VEILED_PREFIX || statLines[0] === CLIENT_STRINGS.VEILED_SUFFIX) && (modInfo.type = "veiled" /* Veiled */, item.isVeiled = !0), parseStatsFromMod(statLines, item, { info: modInfo, stats: [] });
      }
    else {
      let { modType, lines } = parseModType(section);
      parseStatsFromMod(lines, item, { info: {
        type: modType,
        tags: []
      }, stats: [] });
    }
    return "SECTION_PARSED";
  }
  function parseMirrored(section, item) {
    return section[0] === CLIENT_STRINGS.MIRRORED ? (item.isMirrored = !0, "SECTION_PARSED") : "SECTION_SKIPPED";
  }
  function parseSplit(section, item) {
    return section.length === 1 && section[0] === CLIENT_STRINGS.SPLIT ? (item.isSplit = !0, "SECTION_PARSED") : "SECTION_SKIPPED";
  }
  function parseFlask(section, item) {
    if (item.category !== "Flask" /* Flask */) return "PARSER_SKIPPED";
    let isParsed = "SECTION_SKIPPED";
    for (let line of section)
      if (CLIENT_STRINGS.FLASK_CHARGES.test(line)) {
        isParsed = "SECTION_PARSED";
        break;
      }
    return isParsed === "SECTION_PARSED" && parseQualityNested(section, item), isParsed;
  }
  function parseTincture(section, item) {
    return item.category !== "Tincture" /* Tincture */ ? "PARSER_SKIPPED" : parseQualityNested(section, item) ? "SECTION_PARSED" : "SECTION_SKIPPED";
  }
  function parseSentinelCharge(section, item) {
    return item.category !== "Sentinel" /* Sentinel */ ? "PARSER_SKIPPED" : section.length === 1 && section[0].startsWith(CLIENT_STRINGS.SENTINEL_CHARGE) ? (item.sentinelCharge = parseInt(section[0].slice(CLIENT_STRINGS.SENTINEL_CHARGE.length), 10), "SECTION_PARSED") : "SECTION_SKIPPED";
  }
  function parseScryingOrb(section, item) {
    if (item.info.refName !== "Scrying Orb") return "PARSER_SKIPPED";
    if (section.length === 1 && section[0].startsWith(CLIENT_STRINGS.MAP_AREA)) {
      let areaName = section[0].slice(CLIENT_STRINGS.MAP_AREA.length), areaInfo = ITEM_BY_TRANSLATED("AREA", areaName);
      if (!areaInfo) throw new Error("Unknown Area name.");
      return item.mapArea = areaInfo[0], "SECTION_PARSED";
    }
    return "SECTION_SKIPPED";
  }
  function parseEldritchItem(section) {
    for (; section.length; ) {
      let lastLine = section[section.length - 1];
      if (lastLine === CLIENT_STRINGS.ITEM_EATER || lastLine === CLIENT_STRINGS.ITEM_EXARCH)
        section.pop();
      else
        break;
    }
  }
  function parseSynthesised(section, item) {
    return section.length === 1 && section[0] === CLIENT_STRINGS.SECTION_SYNTHESISED ? (item.isSynthesised = !0, item.baseType ? item.baseType = CLIENT_STRINGS.ITEM_SYNTHESISED.exec(item.baseType)[1] : item.name = CLIENT_STRINGS.ITEM_SYNTHESISED.exec(item.name)[1], "SECTION_PARSED") : "SECTION_SKIPPED";
  }
  function parseSuperior(item) {
    (item.rarity === "Normal" /* Normal */ || item.rarity === "Magic" /* Magic */ && item.isUnidentified || item.rarity === "Rare" /* Rare */ && item.isUnidentified || item.rarity === "Unique" /* Unique */ && item.isUnidentified) && CLIENT_STRINGS.ITEM_SUPERIOR.test(item.name) && (item.name = CLIENT_STRINGS.ITEM_SUPERIOR.exec(item.name)[1]);
  }
  function parseVisceraTier(item) {
    let m = CLIENT_STRINGS.VISCERA_TIER.exec(item.name);
    m && !ITEM_BY_TRANSLATED("ITEM", item.name)?.length && ITEM_BY_TRANSLATED("ITEM", m[1])?.length && (item.name = m[1]);
  }
  function parseFoulborn(item) {
    item.rarity !== "Unique" /* Unique */ || item.isUnidentified || CLIENT_STRINGS.FOULBORN_NAME.test(item.name) && (item.name = CLIENT_STRINGS.FOULBORN_NAME.exec(item.name)[1], item.isFoulborn = !0);
  }
  function parseVestigial(item) {
    let re = CLIENT_STRINGS.VESTIGIAL_NAME;
    if (re) {
      if (item.baseType) {
        if (!re.test(item.baseType)) return;
        item.baseType = re.exec(item.baseType)[1];
      } else {
        if (!re.test(item.name)) return;
        item.name = re.exec(item.name)[1];
      }
      item.isVestigial = !0;
    }
  }
  function parseCategoryByHelpText(section, item) {
    return section[0] === CLIENT_STRINGS.BEAST_HELP ? (item.category = "Captured Beast" /* CapturedBeast */, "SECTION_PARSED") : section[0] === CLIENT_STRINGS.METAMORPH_HELP ? (item.category = "Metamorph Sample" /* MetamorphSample */, "SECTION_PARSED") : section[0] === CLIENT_STRINGS.VOIDSTONE_HELP ? (item.category = "Voidstone" /* Voidstone */, "SECTION_PARSED") : "SECTION_SKIPPED";
  }
  function parseHeistContract(section, item) {
    if (item.category !== "Heist Contract" /* HeistContract */) return "PARSER_SKIPPED";
    if (!parseAreaLevelNested(section, item))
      return "SECTION_SKIPPED";
    item.heistContract = {};
    for (let line of section) {
      let jobMatch = line.match(CLIENT_STRINGS.HEIST_CONTRACT_JOB);
      if (jobMatch) {
        switch (jobMatch.groups.job) {
          case CLIENT_STRINGS.HEIST_JOB_LOCKPICKING:
            item.heistContract.requiredJob = "Lockpicking";
            break;
          case CLIENT_STRINGS.HEIST_JOB_BRUTEFORCE:
            item.heistContract.requiredJob = "Brute Force";
            break;
          case CLIENT_STRINGS.HEIST_JOB_PERCEPTION:
            item.heistContract.requiredJob = "Perception";
            break;
          case CLIENT_STRINGS.HEIST_JOB_DEMOLITION:
            item.heistContract.requiredJob = "Demolition";
            break;
          case CLIENT_STRINGS.HEIST_JOB_COUNTERTHAUMATURGY:
            item.heistContract.requiredJob = "Counter-Thaumaturgy";
            break;
          case CLIENT_STRINGS.HEIST_JOB_TRAPDISARMAMENT:
            item.heistContract.requiredJob = "Trap Disarmament";
            break;
          case CLIENT_STRINGS.HEIST_JOB_AGILITY:
            item.heistContract.requiredJob = "Agility";
            break;
          case CLIENT_STRINGS.HEIST_JOB_DECEPTION:
            item.heistContract.requiredJob = "Deception";
            break;
          case CLIENT_STRINGS.HEIST_JOB_ENGINEERING:
            item.heistContract.requiredJob = "Engineering";
            break;
        }
        item.heistContract.jobLevel = Number(jobMatch.groups.level);
        continue;
      }
      let targetMatch = line.match(CLIENT_STRINGS.HEIST_CONTRACT_TARGET);
      if (targetMatch) {
        targetMatch[1] === CLIENT_STRINGS.HEIST_TARGET_PRICELESS && (item.heistContract.targetValue = "Priceless");
        continue;
      }
    }
    return "SECTION_PARSED";
  }
  function parseHeistBlueprint(section, item) {
    if (item.category !== "Heist Blueprint" /* HeistBlueprint */) return "PARSER_SKIPPED";
    if (!parseAreaLevelNested(section, item))
      return "SECTION_SKIPPED";
    item.heistBlueprint = {};
    for (let line of section)
      if (line.startsWith(CLIENT_STRINGS.HEIST_BLUEPRINT_TARGET))
        switch (line.slice(CLIENT_STRINGS.HEIST_BLUEPRINT_TARGET.length)) {
          case CLIENT_STRINGS.HEIST_BLUEPRINT_ENCHANTS:
            item.heistBlueprint.target = "Enchants";
            break;
          case CLIENT_STRINGS.HEIST_BLUEPRINT_GEMS:
            item.heistBlueprint.target = "Gems";
            break;
          case CLIENT_STRINGS.HEIST_BLUEPRINT_REPLICAS:
            item.heistBlueprint.target = "Replicas";
            break;
          case CLIENT_STRINGS.HEIST_BLUEPRINT_TRINKETS:
            item.heistBlueprint.target = "Trinkets";
            break;
        }
      else if (line.startsWith(CLIENT_STRINGS.HEIST_WINGS_REVEALED)) {
        let [revealed, total] = line.slice(CLIENT_STRINGS.HEIST_WINGS_REVEALED.length).split("/");
        item.heistBlueprint.wingsRevealed = parseInt(revealed, 10), item.heistBlueprint.wingsTotal = parseInt(total, 10);
      }
    return "SECTION_PARSED";
  }
  function parseChart(section, item) {
    if (item.category !== "Chart" /* Chart */) return "PARSER_SKIPPED";
    if (!parseAreaLevelNested(section, item))
      return "SECTION_SKIPPED";
    let areaInfo = ITEM_BY_TRANSLATED("AREA", section[0]);
    if (!areaInfo) throw new Error("Unknown Area name.");
    item.mapArea = areaInfo[0];
    for (let line of section)
      parseAreaPropNested(line, item) || line.startsWith(CLIENT_STRINGS.CHART_SULPHUR) && (item.chartSulphur = parseInt(line.slice(CLIENT_STRINGS.CHART_SULPHUR.length), 10));
    return "SECTION_PARSED";
  }
  function parseUltimatum(section, item) {
    if (item.info.refName !== "Inscribed Ultimatum") return "PARSER_SKIPPED";
    if (parseAreaLevelNested(section, item), !item.areaLevel)
      return "SECTION_SKIPPED";
    let challengeByText = /* @__PURE__ */ new Map([
      [CLIENT_STRINGS.ULTIMATUM_CHALLENGE_EXTERMINATE, "Exterminate"],
      [CLIENT_STRINGS.ULTIMATUM_CHALLENGE_SURVIVAL, "Survival"],
      [CLIENT_STRINGS.ULTIMATUM_CHALLENGE_DEFENSE, "Defense"],
      [CLIENT_STRINGS.ULTIMATUM_CHALLENGE_CONQUER, "Conquer"]
    ]), rewardByText = /* @__PURE__ */ new Map([
      [CLIENT_STRINGS.ULTIMATUM_REWARD_DOUBLE_CURRENCY, "DoubleCurrency"],
      [CLIENT_STRINGS.ULTIMATUM_REWARD_DOUBLE_DIVCARDS, "DoubleDivCards"],
      [CLIENT_STRINGS.ULTIMATUM_REWARD_MIRROR_RARE, "MirrorRare"]
    ]);
    item.ultimatum = {};
    for (let line of section) {
      if (CLIENT_STRINGS.ULTIMATUM_CHALLENGE !== void 0 && line.startsWith(CLIENT_STRINGS.ULTIMATUM_CHALLENGE)) {
        item.ultimatum.challenge = challengeByText.get(line.slice(CLIENT_STRINGS.ULTIMATUM_CHALLENGE.length));
        continue;
      }
      let sacrificeMatch = CLIENT_STRINGS.ULTIMATUM_SACRIFICE && line.match(CLIENT_STRINGS.ULTIMATUM_SACRIFICE);
      if (sacrificeMatch) {
        let withQuantity = CLIENT_STRINGS.ULTIMATUM_SACRIFICE_QUANTITY && sacrificeMatch[1].match(CLIENT_STRINGS.ULTIMATUM_SACRIFICE_QUANTITY);
        withQuantity ? (item.ultimatum.sacrifice = withQuantity[1], item.ultimatum.sacrificeQuantity = Number(withQuantity[2])) : item.ultimatum.sacrifice = sacrificeMatch[1];
        continue;
      }
      let rewardMatch = CLIENT_STRINGS.ULTIMATUM_REWARD && line.match(CLIENT_STRINGS.ULTIMATUM_REWARD);
      if (rewardMatch) {
        item.ultimatum.reward = rewardByText.get(rewardMatch[1]) ?? "ExchangeUnique";
        continue;
      }
    }
    return "SECTION_PARSED";
  }
  function areaLevelLabels() {
    let labels = [CLIENT_STRINGS.AREA_LEVEL];
    return CLIENT_STRINGS.AREA_LEVEL_ALT !== void 0 && CLIENT_STRINGS.AREA_LEVEL_ALT.length > 0 && labels.push(CLIENT_STRINGS.AREA_LEVEL_ALT), labels;
  }
  function parseAreaLevelNested(section, item) {
    for (let line of section)
      for (let label of areaLevelLabels())
        if (line.startsWith(label))
          return item.areaLevel = Number(line.slice(label.length)), !0;
    return !1;
  }
  function parseAreaLevel(section, item) {
    return item.info.refName !== "Chronicle of Atzoatl" && item.info.refName !== "Expedition Logbook" && item.info.refName !== "Mirrored Tablet" && item.info.refName !== "Forbidden Tome" && // 海圖由 parseChart 處理,但它若因故沒認領到 section,這裡當備援
    item.category !== "Chart" /* Chart */ ? "PARSER_SKIPPED" : parseAreaLevelNested(section, item) ? "SECTION_PARSED" : "SECTION_SKIPPED";
  }
  function parseAtzoatlRooms(section, item) {
    if (item.info.refName !== "Chronicle of Atzoatl") return "PARSER_SKIPPED";
    if (section[0] !== CLIENT_STRINGS.INCURSION_OPEN) return "SECTION_SKIPPED";
    let state = 1 /* Open */;
    for (let line of section.slice(1)) {
      if (line === CLIENT_STRINGS.INCURSION_OBSTRUCTED) {
        state = 2 /* Obstructed */;
        continue;
      }
      let found = STAT_BY_MATCH_STR(line);
      found ? item.newMods.push({
        info: { tags: [], type: "pseudo" /* Pseudo */ },
        stats: [{
          stat: found.stat,
          translation: {
            string: state === 1 /* Open */ ? found.matcher.string : `${CLIENT_STRINGS.INCURSION_OBSTRUCTED} ${found.matcher.string}`
          },
          roll: { value: state, min: state, max: state, dp: !1, unscalable: !0 }
        }]
      }) : item.unknownModifiers.push({
        text: line,
        type: "pseudo" /* Pseudo */
      });
    }
    return "SECTION_PARSED";
  }
  function parseMirroredTablet(section, item) {
    if (item.info.refName !== "Mirrored Tablet") return "PARSER_SKIPPED";
    if (section.length < 8) return "SECTION_SKIPPED";
    for (let line of section) {
      let found = tryParseTranslation({ string: line, unscalable: !0 }, "pseudo" /* Pseudo */, void 0);
      found ? item.newMods.push({
        info: { tags: [], type: "pseudo" /* Pseudo */ },
        stats: [found]
      }) : item.unknownModifiers.push({
        text: line,
        type: "pseudo" /* Pseudo */
      });
    }
    return "SECTION_PARSED";
  }
  function parseFilledCoffin(section, item) {
    if (item.info.refName !== "Filled Coffin") return "PARSER_SKIPPED";
    if (!section.some((line) => line.endsWith(IMPLICIT_LINE))) return "SECTION_SKIPPED";
    let { lines } = parseModType(section), modInfo = {
      type: "necropolis" /* Necropolis */,
      tags: []
    };
    return parseStatsFromMod(lines, item, { info: modInfo, stats: [] }), "SECTION_PARSED";
  }
  var RITUAL_UNIQUE_MONSTERS = stat("Unique Monsters (Blood-Filled Vessel): #"), RITUAL_OTHER_MONSTERS = stat("Non-Unique Monsters (Blood-Filled Vessel): #");
  function parseBloodFilledVessel(section, item) {
    return item.info.refName !== "Blood-filled Vessel" ? "PARSER_SKIPPED" : parseVesselMonstersNested(section, item) || isVesselBonusSection(section) ? "SECTION_PARSED" : "SECTION_SKIPPED";
  }
  function isLabelOnlyLine(line, label) {
    return line !== void 0 && line.trimEnd() === label.trimEnd();
  }
  function parseVesselMonstersNested(section, item) {
    let label = CLIENT_STRINGS.RITUAL_MONSTERS, otherMonsters = CLIENT_STRINGS.RITUAL_OTHER_MONSTERS;
    if (label === void 0 || otherMonsters === void 0 || !isLabelOnlyLine(section[0], label)) return !1;
    let trailingLabels = [CLIENT_STRINGS.RITUAL_MONSTER_LEVEL, CLIENT_STRINGS.RITUAL_FROM].filter((it) => it !== void 0), uniqueMonsters = 0;
    for (let line of section.slice(1)) {
      if (otherMonsters.test(line) || trailingLabels.some((prefix) => line.startsWith(prefix))) break;
      uniqueMonsters += 1;
    }
    let otherMonstersLine = section.find((line) => otherMonsters.test(line));
    return pushVesselMonsterCount(item, RITUAL_UNIQUE_MONSTERS, uniqueMonsters), otherMonstersLine !== void 0 && pushVesselMonsterCount(
      item,
      RITUAL_OTHER_MONSTERS,
      Number(otherMonsters.exec(otherMonstersLine)[1])
    ), !0;
  }
  function pushVesselMonsterCount(item, ref, count) {
    let found = pseudoStatByRef(ref);
    item.newMods.push({
      info: { tags: [], type: "pseudo" /* Pseudo */ },
      stats: [{
        stat: found,
        translation: found.matchers[0],
        // 數量是點出來的,不是骰出來的 —— 沒有區間,也不會被神聖石改變
        roll: { value: count, min: count, max: count, dp: !1, unscalable: !0 }
      }]
    });
  }
  function isVesselBonusSection(section) {
    let bonuses = CLIENT_STRINGS.RITUAL_VESSEL_BONUSES;
    return bonuses === void 0 || bonuses.length === 0 ? !1 : section.some((line) => bonuses.includes(line));
  }
  function markupConditionParser(text) {
    return text = text.replace(/<<set:.+?>>/g, ""), text = text.replace(/<(if:.+?|elif:.+?|else)>{(.+?)}/g, (_, type, body) => type.startsWith("if:") ? body : ""), text;
  }
  function parseUnannotatedModifiers(sections, item) {
    if (item.rarity !== "Normal" /* Normal */ && item.rarity !== "Magic" /* Magic */ && item.rarity !== "Rare" /* Rare */ && item.rarity !== "Unique" /* Unique */) return;
    let modLike = sections.filter((section) => countRecognizedStats(section, item) > 0);
    if (modLike.length === 0) return;
    let hasAnnotatedMods = item.newMods.some(
      (mod) => mod.info.name !== void 0 || mod.info.tier !== void 0
    );
    modLike.forEach((section, index) => {
      let type = hasAnnotatedMods ? "implicit" /* Implicit */ : modLike.length >= 2 && index === 0 ? "implicit" /* Implicit */ : "explicit" /* Explicit */;
      for (let group of splitByBlankLines(section))
        parseStatsFromMod(group, item, { info: { type, tags: [] }, stats: [] });
      let at = sections.indexOf(section);
      at !== -1 && sections.splice(at, 1);
    });
  }
  function countRecognizedStats(section, item) {
    let lines = section.filter((line) => line.trim().length > 0);
    if (lines.length === 0) return 0;
    let count = 0, iterator = linesToStatStrings(lines), current = iterator.next();
    for (; !current.done; )
      tryParseTranslation(current.value, "explicit" /* Explicit */, item.category) ? (count += 1, current = iterator.next(!0)) : current = iterator.next(!1);
    return count;
  }
  function splitByBlankLines(section) {
    let groups = [], group = [];
    for (let line of section)
      line.trim() === "" ? group.length > 0 && (groups.push(group), group = []) : group.push(line);
    return group.length > 0 && groups.push(group), groups;
  }
  function parseStatsFromMod(lines, item, modifier) {
    if (item.newMods.push(modifier), modifier.info.type === "veiled" /* Veiled */) {
      let found = STAT_BY_MATCH_STR(modifier.info.name);
      found ? modifier.stats.push({
        stat: found.stat,
        translation: found.matcher
      }) : item.unknownModifiers.push({
        text: modifier.info.name,
        type: modifier.info.type
      });
      return;
    }
    let statIterator = linesToStatStrings(lines), stat2 = statIterator.next();
    for (; !stat2.done; ) {
      let parsedStat = tryParseTranslation(stat2.value, modifier.info.type, item.category);
      parsedStat ? (modifier.stats.push(parsedStat), stat2 = statIterator.next(!0)) : stat2 = statIterator.next(!1);
    }
    item.unknownModifiers.push(...stat2.value.map((line) => ({
      text: line,
      type: modifier.info.type
    })));
  }
  function transformToLegacyModifiers(item) {
    item.statsByType = sumStatsByModType(item.newMods);
  }
  function calcBasePercentile(item) {
    let info = item.uniqueBase?.armour ?? item.info.armour;
    info && (item.armourAR && info.ar ? item.basePercentile = calcPropPercentile(item.armourAR, info.ar, QUALITY_STATS.ARMOUR, item) : item.armourEV && info.ev ? item.basePercentile = calcPropPercentile(item.armourEV, info.ev, QUALITY_STATS.EVASION, item) : item.armourES && info.es ? item.basePercentile = calcPropPercentile(item.armourES, info.es, QUALITY_STATS.ENERGY_SHIELD, item) : item.armourWARD && info.ward && (item.basePercentile = calcPropPercentile(item.armourWARD, info.ward, QUALITY_STATS.WARD, item)));
  }
  function calcDisenchantDust(item) {
    if (!item.info.unique?.disenchantValue) return;
    let increaseByFactors = 0;
    if (increaseByFactors += item.influences.length * 50, item.quality && (increaseByFactors += item.quality * 2), item.isCorrupted)
      for (let mod of item.newMods)
        mod.info.generation === "corrupted" && (increaseByFactors += 50);
    let factorsMulti = (increaseByFactors + 100) / 100, term1 = 50, term2 = 2 * (Math.min(Math.max(item.itemLevel, 46), 68) - 46), term3 = Math.floor(3 * (Math.min(Math.max(item.itemLevel, 46), 68) - 46) / 11), term4 = 25 * (Math.min(Math.max(item.itemLevel, 68), 84) - 68), totalMulti = 5 * (term1 + term2 + term3 + term4) * factorsMulti;
    item.dustEquivalent = Math.floor(item.info.unique.disenchantValue * totalMulti);
  }

  // poe1/src/web/price-check/trade/common.ts
  function apiToSatisfySearch(item, stats, filters) {
    return stats.some((s2) => s2.group ? !s2.meta.disabled : !s2.disabled) ? "trade" : tradeTag(item) != null ? "bulk" : "trade";
  }
  function tradeTag(item) {
    return item.info.tradeTag;
  }
  function createRateLimitRules() {
    return {
      SEARCH: /* @__PURE__ */ new Set([new RateLimiter(1, 5)]),
      EXCHANGE: /* @__PURE__ */ new Set([new RateLimiter(1, 5)]),
      FETCH: /* @__PURE__ */ new Set([new RateLimiter(1, 5)])
    };
  }
  var sessions = /* @__PURE__ */ new Map();
  function tradeSession(realm) {
    let s2 = sessions.get(realm);
    return s2 || (s2 = { realm, limits: createRateLimitRules(), cache: new Cache() }, sessions.set(realm, s2)), s2;
  }
  function resetTradeSessions() {
    for (let s2 of sessions.values())
      for (let set of [s2.limits.SEARCH, s2.limits.EXCHANGE, s2.limits.FETCH])
        for (let rl of set) rl.destroy();
    sessions.clear();
  }
  function adjustRateLimits(clientLimits, headers, latencySeconds = 0) {
    if (!headers.has("x-rate-limit-rules")) return;
    let rules = headers.get("x-rate-limit-rules").split(",");
    _adjustRateLimits(
      clientLimits,
      rules.map((rule) => headers.get(`x-rate-limit-${rule}`)).join(","),
      rules.map((rule) => headers.get(`x-rate-limit-${rule}-state`)).join(","),
      latencySeconds
    );
  }
  function _adjustRateLimits(clientLimits, limitStr, stateStr, latencySeconds) {
    let DESYNC_FIX = latencySeconds, limitRuleState = stateStr.split(",").map((rule) => rule.split(":")).map((rule) => Number(rule[0])), limitRule = limitStr.split(",").map((rule) => rule.split(":")).map((rule, idx) => ({
      max: Number(rule[0]),
      window: Number(rule[1]) + DESYNC_FIX,
      state: limitRuleState[idx]
    }));
    for (let limit of clientLimits)
      limitRule.some((serverLimit) => limit.isEqualLimit(serverLimit)) || (clientLimits.delete(limit), limit.destroy());
    for (let limit of clientLimits) {
      let delta = limitRule.find((serverLimit2) => limit.isEqualLimit(serverLimit2)).state - limit.stack.length;
      if (delta !== 0)
        if (delta > 0)
          for (let i = 0; i < Math.min(delta, limit.available); ++i)
            limit.wait();
        else delta < 0;
    }
    serverLimits:
      for (let serverLimit of limitRule) {
        for (let limit of clientLimits)
          if (limit.isEqualLimit(serverLimit)) continue serverLimits;
        let rl = new RateLimiter(serverLimit.max, serverLimit.window);
        clientLimits.add(rl);
        for (let i = 0; i < serverLimit.state; ++i)
          rl.wait();
      }
  }
  function preventQueueCreation(targets) {
    let estimatedMillis = Math.max(...targets.map((target) => {
      let estimated = RateLimiter.estimateTime(target.count, target.limiters), estimatedCleanState = RateLimiter.estimateTime(target.count, target.limiters, !0);
      return estimated === estimatedCleanState ? 0 : estimated;
    }));
    if (estimatedMillis >= 1500)
      throw new Error(`Retry after ${Math.round(estimatedMillis / 1e3)} seconds`);
  }

  // poe1/src/web/price-check/filters/interfaces.ts
  var _INTERNAL_TRADE_IDS = [
    "item.not_group",
    "item.count_one_group",
    "item.base_percentile",
    "item.memory_strands",
    "item.armour",
    "item.evasion_rating",
    "item.energy_shield",
    "item.ward",
    "item.block",
    "item.total_dps",
    "item.physical_dps",
    "item.elemental_dps",
    "item.crit",
    "item.aps",
    "item.has_empty_modifier",
    "item.mercenary_6link",
    "item.map_item_quantity",
    "item.map_atlas_drops",
    // exile-appraiser: 3.30 輿圖掉落物
    "item.map_item_rarity",
    "item.map_pack_size",
    "item.heist_job_lockpicking",
    "item.heist_job_bruteforce",
    "item.heist_job_perception",
    "item.heist_job_demolition",
    "item.heist_job_counterthaumaturgy",
    "item.heist_job_trapdisarmament",
    "item.heist_job_agility",
    "item.heist_job_deception",
    "item.heist_job_engineering",
    "item.heist_target_priceless",
    "item.heist_wings_revealed",
    "item.heist_wings_total",
    "item.chart_sulphur"
  ], INTERNAL_TRADE_IDS = _INTERNAL_TRADE_IDS;

  // node_modules/dot-prop/index.js
  var isObject = (value) => {
    let type = typeof value;
    return value !== null && (type === "object" || type === "function");
  }, disallowedKeys = /* @__PURE__ */ new Set([
    "__proto__",
    "prototype",
    "constructor"
  ]), maxDisallowedKeyLength = Math.max(...[...disallowedKeys].map((key) => key.length)), MAX_ARRAY_INDEX = 1e6, isDigit = (character) => character >= "0" && character <= "9";
  function shouldCoerceToNumber(segment) {
    if (segment === "0")
      return !0;
    if (/^[1-9]\d*$/.test(segment)) {
      let parsedNumber = Number.parseInt(segment, 10);
      return parsedNumber <= Number.MAX_SAFE_INTEGER && parsedNumber <= MAX_ARRAY_INDEX;
    }
    return !1;
  }
  function processSegment(segment, parts) {
    return disallowedKeys.has(segment) ? !1 : (segment && shouldCoerceToNumber(segment) ? parts.push(Number.parseInt(segment, 10)) : parts.push(segment), !0);
  }
  function parsePath(path) {
    if (typeof path != "string")
      throw new TypeError(`Expected a string, got ${typeof path}`);
    let parts = [], currentSegment = "", indexSegment = "", hadProperty = !1, currentPart = "start", isEscaping = !1, position = 0;
    for (let character of path) {
      if (position++, isEscaping) {
        currentSegment += character, isEscaping = !1;
        continue;
      }
      if (character === "\\") {
        if (currentPart === "index")
          throw new Error(`Invalid character '${character}' in an index at position ${position}`);
        if (currentPart === "indexEnd")
          throw new Error(`Invalid character '${character}' after an index at position ${position}`);
        isEscaping = !0, currentPart = currentPart === "start" ? "property" : currentPart;
        continue;
      }
      switch (character) {
        case ".": {
          if (currentPart === "index")
            throw new Error(`Invalid character '${character}' in an index at position ${position}`);
          if (currentPart === "indexEnd") {
            currentPart = "property";
            break;
          }
          if (!processSegment(currentSegment, parts))
            return [];
          currentSegment = "", currentPart = "property";
          break;
        }
        case "[": {
          if (currentPart === "index")
            throw new Error(`Invalid character '${character}' in an index at position ${position}`);
          if (currentPart === "indexEnd") {
            currentPart = "index";
            break;
          }
          if (currentPart === "property" && currentSegment.length <= maxDisallowedKeyLength && disallowedKeys.has(currentSegment))
            return [];
          hadProperty = currentPart === "property", currentPart = "index";
          break;
        }
        case "]": {
          if (currentPart === "indexEnd")
            throw new Error(`Invalid character '${character}' after an index at position ${position}`);
          if (currentPart !== "index") {
            currentPart === "start" && (currentPart = "property"), currentSegment += character;
            break;
          }
          if (indexSegment === "") {
            currentSegment += "[]", currentPart = "property";
            break;
          }
          if ((currentSegment !== "" || hadProperty) && !processSegment(currentSegment, parts))
            return [];
          currentSegment = "", hadProperty = !1;
          let parsedNumber = Number.parseInt(indexSegment, 10), isValidInteger = parsedNumber <= MAX_ARRAY_INDEX && indexSegment === String(parsedNumber);
          parts.push(isValidInteger ? parsedNumber : indexSegment), indexSegment = "", currentPart = "indexEnd";
          break;
        }
        default: {
          if (currentPart === "index") {
            if (!isDigit(character))
              throw new Error(`Invalid character '${character}' in an index at position ${position}`);
            indexSegment += character;
            break;
          }
          if (currentPart === "indexEnd")
            throw new Error(`Invalid character '${character}' after an index at position ${position}`);
          currentPart === "start" && (currentPart = "property"), currentSegment += character;
        }
      }
    }
    switch (isEscaping && (currentSegment += "\\"), currentPart) {
      case "property": {
        if (!processSegment(currentSegment, parts))
          return [];
        break;
      }
      case "index":
        throw new Error("Index was not closed");
      case "start": {
        parts.push("");
        break;
      }
    }
    return parts;
  }
  function normalizePath(path) {
    if (typeof path == "string")
      return parsePath(path);
    if (Array.isArray(path)) {
      let normalized = [];
      for (let [index, segment] of path.entries()) {
        if (typeof segment != "string" && typeof segment != "number")
          throw new TypeError(`Expected a string or number for path segment at index ${index}, got ${typeof segment}`);
        if (typeof segment == "number" && !Number.isFinite(segment))
          throw new TypeError(`Path segment at index ${index} must be a finite number, got ${segment}`);
        if (disallowedKeys.has(segment))
          return [];
        typeof segment == "string" && shouldCoerceToNumber(segment) ? normalized.push(Number.parseInt(segment, 10)) : normalized.push(segment);
      }
      return normalized;
    }
    return [];
  }
  function setProperty(object, path, value) {
    if (!isObject(object) || typeof path != "string" && !Array.isArray(path))
      return object;
    let root = object, pathArray = normalizePath(path);
    if (pathArray.length === 0)
      return object;
    for (let index = 0; index < pathArray.length; index++) {
      let key = pathArray[index];
      if (index === pathArray.length - 1) {
        object[key] = value;
        continue;
      }
      let existingValue = object[key];
      if (isObject(existingValue)) {
        object = existingValue;
        continue;
      }
      let shouldCreateArray = typeof pathArray[index + 1] == "number";
      object[key] = shouldCreateArray ? [] : {}, object = object[key];
    }
    return root;
  }

  // node_modules/luxon/build/es6/luxon.mjs
  var LuxonError = class extends Error {
  }, InvalidDateTimeError = class extends LuxonError {
    constructor(reason) {
      super(`Invalid DateTime: ${reason.toMessage()}`);
    }
  }, InvalidIntervalError = class extends LuxonError {
    constructor(reason) {
      super(`Invalid Interval: ${reason.toMessage()}`);
    }
  }, InvalidDurationError = class extends LuxonError {
    constructor(reason) {
      super(`Invalid Duration: ${reason.toMessage()}`);
    }
  }, ConflictingSpecificationError = class extends LuxonError {
  }, InvalidUnitError = class extends LuxonError {
    constructor(unit) {
      super(`Invalid unit ${unit}`);
    }
  }, InvalidArgumentError = class extends LuxonError {
  }, ZoneIsAbstractError = class extends LuxonError {
    constructor() {
      super("Zone is an abstract class");
    }
  }, n = "numeric", s = "short", l = "long", DATE_SHORT = {
    year: n,
    month: n,
    day: n
  }, DATE_MED = {
    year: n,
    month: s,
    day: n
  }, DATE_MED_WITH_WEEKDAY = {
    year: n,
    month: s,
    day: n,
    weekday: s
  }, DATE_FULL = {
    year: n,
    month: l,
    day: n
  }, DATE_HUGE = {
    year: n,
    month: l,
    day: n,
    weekday: l
  }, TIME_SIMPLE = {
    hour: n,
    minute: n
  }, TIME_WITH_SECONDS = {
    hour: n,
    minute: n,
    second: n
  }, TIME_WITH_SHORT_OFFSET = {
    hour: n,
    minute: n,
    second: n,
    timeZoneName: s
  }, TIME_WITH_LONG_OFFSET = {
    hour: n,
    minute: n,
    second: n,
    timeZoneName: l
  }, TIME_24_SIMPLE = {
    hour: n,
    minute: n,
    hourCycle: "h23"
  }, TIME_24_WITH_SECONDS = {
    hour: n,
    minute: n,
    second: n,
    hourCycle: "h23"
  }, TIME_24_WITH_SHORT_OFFSET = {
    hour: n,
    minute: n,
    second: n,
    hourCycle: "h23",
    timeZoneName: s
  }, TIME_24_WITH_LONG_OFFSET = {
    hour: n,
    minute: n,
    second: n,
    hourCycle: "h23",
    timeZoneName: l
  }, DATETIME_SHORT = {
    year: n,
    month: n,
    day: n,
    hour: n,
    minute: n
  }, DATETIME_SHORT_WITH_SECONDS = {
    year: n,
    month: n,
    day: n,
    hour: n,
    minute: n,
    second: n
  }, DATETIME_MED = {
    year: n,
    month: s,
    day: n,
    hour: n,
    minute: n
  }, DATETIME_MED_WITH_SECONDS = {
    year: n,
    month: s,
    day: n,
    hour: n,
    minute: n,
    second: n
  }, DATETIME_MED_WITH_WEEKDAY = {
    year: n,
    month: s,
    day: n,
    weekday: s,
    hour: n,
    minute: n
  }, DATETIME_FULL = {
    year: n,
    month: l,
    day: n,
    hour: n,
    minute: n,
    timeZoneName: s
  }, DATETIME_FULL_WITH_SECONDS = {
    year: n,
    month: l,
    day: n,
    hour: n,
    minute: n,
    second: n,
    timeZoneName: s
  }, DATETIME_HUGE = {
    year: n,
    month: l,
    day: n,
    weekday: l,
    hour: n,
    minute: n,
    timeZoneName: l
  }, DATETIME_HUGE_WITH_SECONDS = {
    year: n,
    month: l,
    day: n,
    weekday: l,
    hour: n,
    minute: n,
    second: n,
    timeZoneName: l
  }, Zone = class {
    /**
     * The type of zone
     * @abstract
     * @type {string}
     */
    get type() {
      throw new ZoneIsAbstractError();
    }
    /**
     * The name of this zone.
     * @abstract
     * @type {string}
     */
    get name() {
      throw new ZoneIsAbstractError();
    }
    /**
     * The IANA name of this zone.
     * Defaults to `name` if not overwritten by a subclass.
     * @abstract
     * @type {string}
     */
    get ianaName() {
      return this.name;
    }
    /**
     * Returns whether the offset is known to be fixed for the whole year.
     * @abstract
     * @type {boolean}
     */
    get isUniversal() {
      throw new ZoneIsAbstractError();
    }
    /**
     * Returns the offset's common name (such as EST) at the specified timestamp
     * @abstract
     * @param {number} ts - Epoch milliseconds for which to get the name
     * @param {Object} opts - Options to affect the format
     * @param {string} opts.format - What style of offset to return. Accepts 'long' or 'short'.
     * @param {string} opts.locale - What locale to return the offset name in.
     * @return {string}
     */
    offsetName(ts, opts) {
      throw new ZoneIsAbstractError();
    }
    /**
     * Returns the offset's value as a string
     * @abstract
     * @param {number} ts - Epoch milliseconds for which to get the offset
     * @param {string} format - What style of offset to return.
     *                          Accepts 'narrow', 'short', or 'techie'. Returning '+6', '+06:00', or '+0600' respectively
     * @return {string}
     */
    formatOffset(ts, format) {
      throw new ZoneIsAbstractError();
    }
    /**
     * Return the offset in minutes for this zone at the specified timestamp.
     * @abstract
     * @param {number} ts - Epoch milliseconds for which to compute the offset
     * @return {number}
     */
    offset(ts) {
      throw new ZoneIsAbstractError();
    }
    /**
     * Return whether this Zone is equal to another zone
     * @abstract
     * @param {Zone} otherZone - the zone to compare
     * @return {boolean}
     */
    equals(otherZone) {
      throw new ZoneIsAbstractError();
    }
    /**
     * Return whether this Zone is valid.
     * @abstract
     * @type {boolean}
     */
    get isValid() {
      throw new ZoneIsAbstractError();
    }
  }, singleton$1 = null, SystemZone = class _SystemZone extends Zone {
    /**
     * Get a singleton instance of the local zone
     * @return {SystemZone}
     */
    static get instance() {
      return singleton$1 === null && (singleton$1 = new _SystemZone()), singleton$1;
    }
    /** @override **/
    get type() {
      return "system";
    }
    /** @override **/
    get name() {
      return new Intl.DateTimeFormat().resolvedOptions().timeZone;
    }
    /** @override **/
    get isUniversal() {
      return !1;
    }
    /** @override **/
    offsetName(ts, { format, locale }) {
      return parseZoneInfo(ts, format, locale);
    }
    /** @override **/
    formatOffset(ts, format) {
      return formatOffset(this.offset(ts), format);
    }
    /** @override **/
    offset(ts) {
      return -new Date(ts).getTimezoneOffset();
    }
    /** @override **/
    equals(otherZone) {
      return otherZone.type === "system";
    }
    /** @override **/
    get isValid() {
      return !0;
    }
  }, dtfCache = /* @__PURE__ */ new Map();
  function makeDTF(zoneName) {
    let dtf = dtfCache.get(zoneName);
    return dtf === void 0 && (dtf = new Intl.DateTimeFormat("en-US", {
      hour12: !1,
      timeZone: zoneName,
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      second: "2-digit",
      era: "short"
    }), dtfCache.set(zoneName, dtf)), dtf;
  }
  var typeToPos = {
    year: 0,
    month: 1,
    day: 2,
    era: 3,
    hour: 4,
    minute: 5,
    second: 6
  };
  function hackyOffset(dtf, date) {
    let formatted = dtf.format(date).replace(/\u200E/g, ""), parsed = /(\d+)\/(\d+)\/(\d+) (AD|BC),? (\d+):(\d+):(\d+)/.exec(formatted), [, fMonth, fDay, fYear, fadOrBc, fHour, fMinute, fSecond] = parsed;
    return [fYear, fMonth, fDay, fadOrBc, fHour, fMinute, fSecond];
  }
  function partsOffset(dtf, date) {
    let formatted = dtf.formatToParts(date), filled = [];
    for (let i = 0; i < formatted.length; i++) {
      let { type, value } = formatted[i], pos2 = typeToPos[type];
      type === "era" ? filled[pos2] = value : isUndefined(pos2) || (filled[pos2] = parseInt(value, 10));
    }
    return filled;
  }
  var ianaZoneCache = /* @__PURE__ */ new Map(), IANAZone = class _IANAZone extends Zone {
    /**
     * @param {string} name - Zone name
     * @return {IANAZone}
     */
    static create(name) {
      let zone = ianaZoneCache.get(name);
      return zone === void 0 && ianaZoneCache.set(name, zone = new _IANAZone(name)), zone;
    }
    /**
     * Reset local caches. Should only be necessary in testing scenarios.
     * @return {void}
     */
    static resetCache() {
      ianaZoneCache.clear(), dtfCache.clear();
    }
    /**
     * Returns whether the provided string is a valid specifier. This only checks the string's format, not that the specifier identifies a known zone; see isValidZone for that.
     * @param {string} s - The string to check validity on
     * @example IANAZone.isValidSpecifier("America/New_York") //=> true
     * @example IANAZone.isValidSpecifier("Sport~~blorp") //=> false
     * @deprecated For backward compatibility, this forwards to isValidZone, better use `isValidZone()` directly instead.
     * @return {boolean}
     */
    static isValidSpecifier(s2) {
      return this.isValidZone(s2);
    }
    /**
     * Returns whether the provided string identifies a real zone
     * @param {string} zone - The string to check
     * @example IANAZone.isValidZone("America/New_York") //=> true
     * @example IANAZone.isValidZone("Fantasia/Castle") //=> false
     * @example IANAZone.isValidZone("Sport~~blorp") //=> false
     * @return {boolean}
     */
    static isValidZone(zone) {
      if (!zone)
        return !1;
      try {
        return new Intl.DateTimeFormat("en-US", { timeZone: zone }).format(), !0;
      } catch {
        return !1;
      }
    }
    constructor(name) {
      super(), this.zoneName = name, this.valid = _IANAZone.isValidZone(name);
    }
    /**
     * The type of zone. `iana` for all instances of `IANAZone`.
     * @override
     * @type {string}
     */
    get type() {
      return "iana";
    }
    /**
     * The name of this zone (i.e. the IANA zone name).
     * @override
     * @type {string}
     */
    get name() {
      return this.zoneName;
    }
    /**
     * Returns whether the offset is known to be fixed for the whole year:
     * Always returns false for all IANA zones.
     * @override
     * @type {boolean}
     */
    get isUniversal() {
      return !1;
    }
    /**
     * Returns the offset's common name (such as EST) at the specified timestamp
     * @override
     * @param {number} ts - Epoch milliseconds for which to get the name
     * @param {Object} opts - Options to affect the format
     * @param {string} opts.format - What style of offset to return. Accepts 'long' or 'short'.
     * @param {string} opts.locale - What locale to return the offset name in.
     * @return {string}
     */
    offsetName(ts, { format, locale }) {
      return parseZoneInfo(ts, format, locale, this.name);
    }
    /**
     * Returns the offset's value as a string
     * @override
     * @param {number} ts - Epoch milliseconds for which to get the offset
     * @param {string} format - What style of offset to return.
     *                          Accepts 'narrow', 'short', or 'techie'. Returning '+6', '+06:00', or '+0600' respectively
     * @return {string}
     */
    formatOffset(ts, format) {
      return formatOffset(this.offset(ts), format);
    }
    /**
     * Return the offset in minutes for this zone at the specified timestamp.
     * @override
     * @param {number} ts - Epoch milliseconds for which to compute the offset
     * @return {number}
     */
    offset(ts) {
      if (!this.valid) return NaN;
      let date = new Date(ts);
      if (isNaN(date)) return NaN;
      let dtf = makeDTF(this.name), [year, month, day, adOrBc, hour, minute, second] = dtf.formatToParts ? partsOffset(dtf, date) : hackyOffset(dtf, date);
      adOrBc === "BC" && (year = -Math.abs(year) + 1);
      let asUTC = objToLocalTS({
        year,
        month,
        day,
        hour: hour === 24 ? 0 : hour,
        minute,
        second,
        millisecond: 0
      }), asTS = +date, over = asTS % 1e3;
      return asTS -= over >= 0 ? over : 1e3 + over, (asUTC - asTS) / (60 * 1e3);
    }
    /**
     * Return whether this Zone is equal to another zone
     * @override
     * @param {Zone} otherZone - the zone to compare
     * @return {boolean}
     */
    equals(otherZone) {
      return otherZone.type === "iana" && otherZone.name === this.name;
    }
    /**
     * Return whether this Zone is valid.
     * @override
     * @type {boolean}
     */
    get isValid() {
      return this.valid;
    }
  }, intlLFCache = {};
  function getCachedLF(locString, opts = {}) {
    let key = JSON.stringify([locString, opts]), dtf = intlLFCache[key];
    return dtf || (dtf = new Intl.ListFormat(locString, opts), intlLFCache[key] = dtf), dtf;
  }
  var intlDTCache = /* @__PURE__ */ new Map();
  function getCachedDTF(locString, opts = {}) {
    let key = JSON.stringify([locString, opts]), dtf = intlDTCache.get(key);
    return dtf === void 0 && (dtf = new Intl.DateTimeFormat(locString, opts), intlDTCache.set(key, dtf)), dtf;
  }
  var intlNumCache = /* @__PURE__ */ new Map();
  function getCachedINF(locString, opts = {}) {
    let key = JSON.stringify([locString, opts]), inf = intlNumCache.get(key);
    return inf === void 0 && (inf = new Intl.NumberFormat(locString, opts), intlNumCache.set(key, inf)), inf;
  }
  var intlRelCache = /* @__PURE__ */ new Map();
  function getCachedRTF(locString, opts = {}) {
    let { base, ...cacheKeyOpts } = opts, key = JSON.stringify([locString, cacheKeyOpts]), inf = intlRelCache.get(key);
    return inf === void 0 && (inf = new Intl.RelativeTimeFormat(locString, opts), intlRelCache.set(key, inf)), inf;
  }
  var sysLocaleCache = null;
  function systemLocale() {
    return sysLocaleCache || (sysLocaleCache = new Intl.DateTimeFormat().resolvedOptions().locale, sysLocaleCache);
  }
  var intlResolvedOptionsCache = /* @__PURE__ */ new Map();
  function getCachedIntResolvedOptions(locString) {
    let opts = intlResolvedOptionsCache.get(locString);
    return opts === void 0 && (opts = new Intl.DateTimeFormat(locString).resolvedOptions(), intlResolvedOptionsCache.set(locString, opts)), opts;
  }
  var weekInfoCache = /* @__PURE__ */ new Map();
  function getCachedWeekInfo(locString) {
    let data = weekInfoCache.get(locString);
    if (!data) {
      let locale = new Intl.Locale(locString);
      data = "getWeekInfo" in locale ? locale.getWeekInfo() : locale.weekInfo, "minimalDays" in data || (data = { ...fallbackWeekSettings, ...data }), weekInfoCache.set(locString, data);
    }
    return data;
  }
  function parseLocaleString(localeStr) {
    let xIndex = localeStr.indexOf("-x-");
    xIndex !== -1 && (localeStr = localeStr.substring(0, xIndex));
    let uIndex = localeStr.indexOf("-u-");
    if (uIndex === -1)
      return [localeStr];
    {
      let options, selectedStr;
      try {
        options = getCachedDTF(localeStr).resolvedOptions(), selectedStr = localeStr;
      } catch {
        let smaller = localeStr.substring(0, uIndex);
        options = getCachedDTF(smaller).resolvedOptions(), selectedStr = smaller;
      }
      let { numberingSystem, calendar } = options;
      return [selectedStr, numberingSystem, calendar];
    }
  }
  function intlConfigString(localeStr, numberingSystem, outputCalendar) {
    return (outputCalendar || numberingSystem) && (localeStr.includes("-u-") || (localeStr += "-u"), outputCalendar && (localeStr += `-ca-${outputCalendar}`), numberingSystem && (localeStr += `-nu-${numberingSystem}`)), localeStr;
  }
  function mapMonths(f) {
    let ms = [];
    for (let i = 1; i <= 12; i++) {
      let dt = DateTime.utc(2009, i, 1);
      ms.push(f(dt));
    }
    return ms;
  }
  function mapWeekdays(f) {
    let ms = [];
    for (let i = 1; i <= 7; i++) {
      let dt = DateTime.utc(2016, 11, 13 + i);
      ms.push(f(dt));
    }
    return ms;
  }
  function listStuff(loc, length, englishFn, intlFn) {
    let mode = loc.listingMode();
    return mode === "error" ? null : mode === "en" ? englishFn(length) : intlFn(length);
  }
  function supportsFastNumbers(loc) {
    return loc.numberingSystem && loc.numberingSystem !== "latn" ? !1 : loc.numberingSystem === "latn" || !loc.locale || loc.locale.startsWith("en") || getCachedIntResolvedOptions(loc.locale).numberingSystem === "latn";
  }
  var PolyNumberFormatter = class {
    constructor(intl, forceSimple, opts) {
      this.padTo = opts.padTo || 0, this.floor = opts.floor || !1;
      let { padTo, floor, ...otherOpts } = opts;
      if (!forceSimple || Object.keys(otherOpts).length > 0) {
        let intlOpts = { useGrouping: !1, ...opts };
        opts.padTo > 0 && (intlOpts.minimumIntegerDigits = opts.padTo), this.inf = getCachedINF(intl, intlOpts);
      }
    }
    format(i) {
      if (this.inf) {
        let fixed = this.floor ? Math.floor(i) : i;
        return this.inf.format(fixed);
      } else {
        let fixed = this.floor ? Math.floor(i) : roundTo(i, 3);
        return padStart(fixed, this.padTo);
      }
    }
  }, PolyDateFormatter = class {
    constructor(dt, intl, opts) {
      this.opts = opts, this.originalZone = void 0;
      let z;
      if (this.opts.timeZone)
        this.dt = dt;
      else if (dt.zone.type === "fixed") {
        let gmtOffset = -1 * (dt.offset / 60), offsetZ = gmtOffset >= 0 ? `Etc/GMT+${gmtOffset}` : `Etc/GMT${gmtOffset}`;
        dt.offset !== 0 && IANAZone.create(offsetZ).valid ? (z = offsetZ, this.dt = dt) : (z = "UTC", this.dt = dt.offset === 0 ? dt : dt.setZone("UTC").plus({ minutes: dt.offset }), this.originalZone = dt.zone);
      } else dt.zone.type === "system" ? this.dt = dt : dt.zone.type === "iana" ? (this.dt = dt, z = dt.zone.name) : (z = "UTC", this.dt = dt.setZone("UTC").plus({ minutes: dt.offset }), this.originalZone = dt.zone);
      let intlOpts = { ...this.opts };
      intlOpts.timeZone = intlOpts.timeZone || z, this.dtf = getCachedDTF(intl, intlOpts);
    }
    format() {
      return this.originalZone ? this.formatToParts().map(({ value }) => value).join("") : this.dtf.format(this.dt.toJSDate());
    }
    formatToParts() {
      let parts = this.dtf.formatToParts(this.dt.toJSDate());
      return this.originalZone ? parts.map((part) => {
        if (part.type === "timeZoneName") {
          let offsetName = this.originalZone.offsetName(this.dt.ts, {
            locale: this.dt.locale,
            format: this.opts.timeZoneName
          });
          return {
            ...part,
            value: offsetName
          };
        } else
          return part;
      }) : parts;
    }
    resolvedOptions() {
      return this.dtf.resolvedOptions();
    }
  }, PolyRelFormatter = class {
    constructor(intl, isEnglish, opts) {
      this.opts = { style: "long", ...opts }, !isEnglish && hasRelative() && (this.rtf = getCachedRTF(intl, opts));
    }
    format(count, unit) {
      return this.rtf ? this.rtf.format(count, unit) : formatRelativeTime(unit, count, this.opts.numeric, this.opts.style !== "long");
    }
    formatToParts(count, unit) {
      return this.rtf ? this.rtf.formatToParts(count, unit) : [];
    }
  }, fallbackWeekSettings = {
    firstDay: 1,
    minimalDays: 4,
    weekend: [6, 7]
  }, Locale = class _Locale {
    static fromOpts(opts) {
      return _Locale.create(
        opts.locale,
        opts.numberingSystem,
        opts.outputCalendar,
        opts.weekSettings,
        opts.defaultToEN
      );
    }
    static create(locale, numberingSystem, outputCalendar, weekSettings, defaultToEN = !1) {
      let specifiedLocale = locale || Settings.defaultLocale, localeR = specifiedLocale || (defaultToEN ? "en-US" : systemLocale()), numberingSystemR = numberingSystem || Settings.defaultNumberingSystem, outputCalendarR = outputCalendar || Settings.defaultOutputCalendar, weekSettingsR = validateWeekSettings(weekSettings) || Settings.defaultWeekSettings;
      return new _Locale(localeR, numberingSystemR, outputCalendarR, weekSettingsR, specifiedLocale);
    }
    static resetCache() {
      sysLocaleCache = null, intlDTCache.clear(), intlNumCache.clear(), intlRelCache.clear(), intlResolvedOptionsCache.clear(), weekInfoCache.clear();
    }
    static fromObject({ locale, numberingSystem, outputCalendar, weekSettings } = {}) {
      return _Locale.create(locale, numberingSystem, outputCalendar, weekSettings);
    }
    constructor(locale, numbering, outputCalendar, weekSettings, specifiedLocale) {
      let [parsedLocale, parsedNumberingSystem, parsedOutputCalendar] = parseLocaleString(locale);
      this.locale = parsedLocale, this.numberingSystem = numbering || parsedNumberingSystem || null, this.outputCalendar = outputCalendar || parsedOutputCalendar || null, this.weekSettings = weekSettings, this.intl = intlConfigString(this.locale, this.numberingSystem, this.outputCalendar), this.weekdaysCache = { format: {}, standalone: {} }, this.monthsCache = { format: {}, standalone: {} }, this.meridiemCache = null, this.eraCache = {}, this.specifiedLocale = specifiedLocale, this.fastNumbersCached = null;
    }
    get fastNumbers() {
      return this.fastNumbersCached == null && (this.fastNumbersCached = supportsFastNumbers(this)), this.fastNumbersCached;
    }
    listingMode() {
      let isActuallyEn = this.isEnglish(), hasNoWeirdness = (this.numberingSystem === null || this.numberingSystem === "latn") && (this.outputCalendar === null || this.outputCalendar === "gregory");
      return isActuallyEn && hasNoWeirdness ? "en" : "intl";
    }
    clone(alts) {
      return !alts || Object.getOwnPropertyNames(alts).length === 0 ? this : _Locale.create(
        alts.locale || this.specifiedLocale,
        alts.numberingSystem || this.numberingSystem,
        alts.outputCalendar || this.outputCalendar,
        validateWeekSettings(alts.weekSettings) || this.weekSettings,
        alts.defaultToEN || !1
      );
    }
    redefaultToEN(alts = {}) {
      return this.clone({ ...alts, defaultToEN: !0 });
    }
    redefaultToSystem(alts = {}) {
      return this.clone({ ...alts, defaultToEN: !1 });
    }
    months(length, format = !1) {
      return listStuff(this, length, months, () => {
        let monthSpecialCase = this.intl === "ja" || this.intl.startsWith("ja-");
        format &= !monthSpecialCase;
        let intl = format ? { month: length, day: "numeric" } : { month: length }, formatStr = format ? "format" : "standalone";
        if (!this.monthsCache[formatStr][length]) {
          let mapper = monthSpecialCase ? (dt) => this.dtFormatter(dt, intl).format() : (dt) => this.extract(dt, intl, "month");
          this.monthsCache[formatStr][length] = mapMonths(mapper);
        }
        return this.monthsCache[formatStr][length];
      });
    }
    weekdays(length, format = !1) {
      return listStuff(this, length, weekdays, () => {
        let intl = format ? { weekday: length, year: "numeric", month: "long", day: "numeric" } : { weekday: length }, formatStr = format ? "format" : "standalone";
        return this.weekdaysCache[formatStr][length] || (this.weekdaysCache[formatStr][length] = mapWeekdays(
          (dt) => this.extract(dt, intl, "weekday")
        )), this.weekdaysCache[formatStr][length];
      });
    }
    meridiems() {
      return listStuff(
        this,
        void 0,
        () => meridiems,
        () => {
          if (!this.meridiemCache) {
            let intl = { hour: "numeric", hourCycle: "h12" };
            this.meridiemCache = [DateTime.utc(2016, 11, 13, 9), DateTime.utc(2016, 11, 13, 19)].map(
              (dt) => this.extract(dt, intl, "dayperiod")
            );
          }
          return this.meridiemCache;
        }
      );
    }
    eras(length) {
      return listStuff(this, length, eras, () => {
        let intl = { era: length };
        return this.eraCache[length] || (this.eraCache[length] = [DateTime.utc(-40, 1, 1), DateTime.utc(2017, 1, 1)].map(
          (dt) => this.extract(dt, intl, "era")
        )), this.eraCache[length];
      });
    }
    extract(dt, intlOpts, field) {
      let df = this.dtFormatter(dt, intlOpts), results = df.formatToParts(), matching = results.find((m) => m.type.toLowerCase() === field);
      return matching ? matching.value : null;
    }
    numberFormatter(opts = {}) {
      return new PolyNumberFormatter(this.intl, opts.forceSimple || this.fastNumbers, opts);
    }
    dtFormatter(dt, intlOpts = {}) {
      return new PolyDateFormatter(dt, this.intl, intlOpts);
    }
    relFormatter(opts = {}) {
      return new PolyRelFormatter(this.intl, this.isEnglish(), opts);
    }
    listFormatter(opts = {}) {
      return getCachedLF(this.intl, opts);
    }
    isEnglish() {
      return this.locale === "en" || this.locale.toLowerCase() === "en-us" || getCachedIntResolvedOptions(this.intl).locale.startsWith("en-us");
    }
    getWeekSettings() {
      return this.weekSettings ? this.weekSettings : hasLocaleWeekInfo() ? getCachedWeekInfo(this.locale) : fallbackWeekSettings;
    }
    getStartOfWeek() {
      return this.getWeekSettings().firstDay;
    }
    getMinDaysInFirstWeek() {
      return this.getWeekSettings().minimalDays;
    }
    getWeekendDays() {
      return this.getWeekSettings().weekend;
    }
    equals(other) {
      return this.locale === other.locale && this.numberingSystem === other.numberingSystem && this.outputCalendar === other.outputCalendar;
    }
    toString() {
      return `Locale(${this.locale}, ${this.numberingSystem}, ${this.outputCalendar})`;
    }
  }, singleton = null, FixedOffsetZone = class _FixedOffsetZone extends Zone {
    /**
     * Get a singleton instance of UTC
     * @return {FixedOffsetZone}
     */
    static get utcInstance() {
      return singleton === null && (singleton = new _FixedOffsetZone(0)), singleton;
    }
    /**
     * Get an instance with a specified offset
     * @param {number} offset - The offset in minutes
     * @return {FixedOffsetZone}
     */
    static instance(offset2) {
      return offset2 === 0 ? _FixedOffsetZone.utcInstance : new _FixedOffsetZone(offset2);
    }
    /**
     * Get an instance of FixedOffsetZone from a UTC offset string, like "UTC+6"
     * @param {string} s - The offset string to parse
     * @example FixedOffsetZone.parseSpecifier("UTC+6")
     * @example FixedOffsetZone.parseSpecifier("UTC+06")
     * @example FixedOffsetZone.parseSpecifier("UTC-6:00")
     * @return {FixedOffsetZone}
     */
    static parseSpecifier(s2) {
      if (s2) {
        let r = s2.match(/^utc(?:([+-]\d{1,2})(?::(\d{2}))?)?$/i);
        if (r)
          return new _FixedOffsetZone(signedOffset(r[1], r[2]));
      }
      return null;
    }
    constructor(offset2) {
      super(), this.fixed = offset2;
    }
    /**
     * The type of zone. `fixed` for all instances of `FixedOffsetZone`.
     * @override
     * @type {string}
     */
    get type() {
      return "fixed";
    }
    /**
     * The name of this zone.
     * All fixed zones' names always start with "UTC" (plus optional offset)
     * @override
     * @type {string}
     */
    get name() {
      return this.fixed === 0 ? "UTC" : `UTC${formatOffset(this.fixed, "narrow")}`;
    }
    /**
     * The IANA name of this zone, i.e. `Etc/UTC` or `Etc/GMT+/-nn`
     *
     * @override
     * @type {string}
     */
    get ianaName() {
      return this.fixed === 0 ? "Etc/UTC" : `Etc/GMT${formatOffset(-this.fixed, "narrow")}`;
    }
    /**
     * Returns the offset's common name at the specified timestamp.
     *
     * For fixed offset zones this equals to the zone name.
     * @override
     */
    offsetName() {
      return this.name;
    }
    /**
     * Returns the offset's value as a string
     * @override
     * @param {number} ts - Epoch milliseconds for which to get the offset
     * @param {string} format - What style of offset to return.
     *                          Accepts 'narrow', 'short', or 'techie'. Returning '+6', '+06:00', or '+0600' respectively
     * @return {string}
     */
    formatOffset(ts, format) {
      return formatOffset(this.fixed, format);
    }
    /**
     * Returns whether the offset is known to be fixed for the whole year:
     * Always returns true for all fixed offset zones.
     * @override
     * @type {boolean}
     */
    get isUniversal() {
      return !0;
    }
    /**
     * Return the offset in minutes for this zone at the specified timestamp.
     *
     * For fixed offset zones, this is constant and does not depend on a timestamp.
     * @override
     * @return {number}
     */
    offset() {
      return this.fixed;
    }
    /**
     * Return whether this Zone is equal to another zone (i.e. also fixed and same offset)
     * @override
     * @param {Zone} otherZone - the zone to compare
     * @return {boolean}
     */
    equals(otherZone) {
      return otherZone.type === "fixed" && otherZone.fixed === this.fixed;
    }
    /**
     * Return whether this Zone is valid:
     * All fixed offset zones are valid.
     * @override
     * @type {boolean}
     */
    get isValid() {
      return !0;
    }
  }, InvalidZone = class extends Zone {
    constructor(zoneName) {
      super(), this.zoneName = zoneName;
    }
    /** @override **/
    get type() {
      return "invalid";
    }
    /** @override **/
    get name() {
      return this.zoneName;
    }
    /** @override **/
    get isUniversal() {
      return !1;
    }
    /** @override **/
    offsetName() {
      return null;
    }
    /** @override **/
    formatOffset() {
      return "";
    }
    /** @override **/
    offset() {
      return NaN;
    }
    /** @override **/
    equals() {
      return !1;
    }
    /** @override **/
    get isValid() {
      return !1;
    }
  };
  function normalizeZone(input, defaultZone2) {
    if (isUndefined(input) || input === null)
      return defaultZone2;
    if (input instanceof Zone)
      return input;
    if (isString(input)) {
      let lowered = input.toLowerCase();
      return lowered === "default" ? defaultZone2 : lowered === "local" || lowered === "system" ? SystemZone.instance : lowered === "utc" || lowered === "gmt" ? FixedOffsetZone.utcInstance : FixedOffsetZone.parseSpecifier(lowered) || IANAZone.create(input);
    } else return isNumber(input) ? FixedOffsetZone.instance(input) : typeof input == "object" && "offset" in input && typeof input.offset == "function" ? input : new InvalidZone(input);
  }
  var numberingSystems = {
    arab: "[٠-٩]",
    arabext: "[۰-۹]",
    bali: "[᭐-᭙]",
    beng: "[০-৯]",
    deva: "[०-९]",
    fullwide: "[０-９]",
    gujr: "[૦-૯]",
    hanidec: "[〇|一|二|三|四|五|六|七|八|九]",
    khmr: "[០-៩]",
    knda: "[೦-೯]",
    laoo: "[໐-໙]",
    limb: "[᥆-᥏]",
    mlym: "[൦-൯]",
    mong: "[᠐-᠙]",
    mymr: "[၀-၉]",
    orya: "[୦-୯]",
    tamldec: "[௦-௯]",
    telu: "[౦-౯]",
    thai: "[๐-๙]",
    tibt: "[༠-༩]",
    latn: "\\d"
  }, numberingSystemsUTF16 = {
    arab: [1632, 1641],
    arabext: [1776, 1785],
    bali: [6992, 7001],
    beng: [2534, 2543],
    deva: [2406, 2415],
    fullwide: [65296, 65303],
    gujr: [2790, 2799],
    khmr: [6112, 6121],
    knda: [3302, 3311],
    laoo: [3792, 3801],
    limb: [6470, 6479],
    mlym: [3430, 3439],
    mong: [6160, 6169],
    mymr: [4160, 4169],
    orya: [2918, 2927],
    tamldec: [3046, 3055],
    telu: [3174, 3183],
    thai: [3664, 3673],
    tibt: [3872, 3881]
  }, hanidecChars = numberingSystems.hanidec.replace(/[\[|\]]/g, "").split("");
  function parseDigits(str2) {
    let value = parseInt(str2, 10);
    if (isNaN(value)) {
      value = "";
      for (let i = 0; i < str2.length; i++) {
        let code = str2.charCodeAt(i);
        if (str2[i].search(numberingSystems.hanidec) !== -1)
          value += hanidecChars.indexOf(str2[i]);
        else
          for (let key in numberingSystemsUTF16) {
            let [min, max] = numberingSystemsUTF16[key];
            code >= min && code <= max && (value += code - min);
          }
      }
      return parseInt(value, 10);
    } else
      return value;
  }
  var digitRegexCache = /* @__PURE__ */ new Map();
  function resetDigitRegexCache() {
    digitRegexCache.clear();
  }
  function digitRegex({ numberingSystem }, append = "") {
    let ns = numberingSystem || "latn", appendCache = digitRegexCache.get(ns);
    appendCache === void 0 && (appendCache = /* @__PURE__ */ new Map(), digitRegexCache.set(ns, appendCache));
    let regex = appendCache.get(append);
    return regex === void 0 && (regex = new RegExp(`${numberingSystems[ns]}${append}`), appendCache.set(append, regex)), regex;
  }
  var now = () => Date.now(), defaultZone = "system", defaultLocale = null, defaultNumberingSystem = null, defaultOutputCalendar = null, twoDigitCutoffYear = 60, throwOnInvalid, defaultWeekSettings = null, Settings = class {
    /**
     * Get the callback for returning the current timestamp.
     * @type {function}
     */
    static get now() {
      return now;
    }
    /**
     * Set the callback for returning the current timestamp.
     * The function should return a number, which will be interpreted as an Epoch millisecond count
     * @type {function}
     * @example Settings.now = () => Date.now() + 3000 // pretend it is 3 seconds in the future
     * @example Settings.now = () => 0 // always pretend it's Jan 1, 1970 at midnight in UTC time
     */
    static set now(n2) {
      now = n2;
    }
    /**
     * Set the default time zone to create DateTimes in. Does not affect existing instances.
     * Use the value "system" to reset this value to the system's time zone.
     * @type {string}
     */
    static set defaultZone(zone) {
      defaultZone = zone;
    }
    /**
     * Get the default time zone object currently used to create DateTimes. Does not affect existing instances.
     * The default value is the system's time zone (the one set on the machine that runs this code).
     * @type {Zone}
     */
    static get defaultZone() {
      return normalizeZone(defaultZone, SystemZone.instance);
    }
    /**
     * Get the default locale to create DateTimes with. Does not affect existing instances.
     * @type {string}
     */
    static get defaultLocale() {
      return defaultLocale;
    }
    /**
     * Set the default locale to create DateTimes with. Does not affect existing instances.
     * @type {string}
     */
    static set defaultLocale(locale) {
      defaultLocale = locale;
    }
    /**
     * Get the default numbering system to create DateTimes with. Does not affect existing instances.
     * @type {string}
     */
    static get defaultNumberingSystem() {
      return defaultNumberingSystem;
    }
    /**
     * Set the default numbering system to create DateTimes with. Does not affect existing instances.
     * @type {string}
     */
    static set defaultNumberingSystem(numberingSystem) {
      defaultNumberingSystem = numberingSystem;
    }
    /**
     * Get the default output calendar to create DateTimes with. Does not affect existing instances.
     * @type {string}
     */
    static get defaultOutputCalendar() {
      return defaultOutputCalendar;
    }
    /**
     * Set the default output calendar to create DateTimes with. Does not affect existing instances.
     * @type {string}
     */
    static set defaultOutputCalendar(outputCalendar) {
      defaultOutputCalendar = outputCalendar;
    }
    /**
     * @typedef {Object} WeekSettings
     * @property {number} firstDay
     * @property {number} minimalDays
     * @property {number[]} weekend
     */
    /**
     * @return {WeekSettings|null}
     */
    static get defaultWeekSettings() {
      return defaultWeekSettings;
    }
    /**
     * Allows overriding the default locale week settings, i.e. the start of the week, the weekend and
     * how many days are required in the first week of a year.
     * Does not affect existing instances.
     *
     * @param {WeekSettings|null} weekSettings
     */
    static set defaultWeekSettings(weekSettings) {
      defaultWeekSettings = validateWeekSettings(weekSettings);
    }
    /**
     * Get the cutoff year for whether a 2-digit year string is interpreted in the current or previous century. Numbers higher than the cutoff will be considered to mean 19xx and numbers lower or equal to the cutoff will be considered 20xx.
     * @type {number}
     */
    static get twoDigitCutoffYear() {
      return twoDigitCutoffYear;
    }
    /**
     * Set the cutoff year for whether a 2-digit year string is interpreted in the current or previous century. Numbers higher than the cutoff will be considered to mean 19xx and numbers lower or equal to the cutoff will be considered 20xx.
     * @type {number}
     * @example Settings.twoDigitCutoffYear = 0 // all 'yy' are interpreted as 20th century
     * @example Settings.twoDigitCutoffYear = 99 // all 'yy' are interpreted as 21st century
     * @example Settings.twoDigitCutoffYear = 50 // '49' -> 2049; '50' -> 1950
     * @example Settings.twoDigitCutoffYear = 1950 // interpreted as 50
     * @example Settings.twoDigitCutoffYear = 2050 // ALSO interpreted as 50
     */
    static set twoDigitCutoffYear(cutoffYear) {
      twoDigitCutoffYear = cutoffYear % 100;
    }
    /**
     * Get whether Luxon will throw when it encounters invalid DateTimes, Durations, or Intervals
     * @type {boolean}
     */
    static get throwOnInvalid() {
      return throwOnInvalid;
    }
    /**
     * Set whether Luxon will throw when it encounters invalid DateTimes, Durations, or Intervals
     * @type {boolean}
     */
    static set throwOnInvalid(t2) {
      throwOnInvalid = t2;
    }
    /**
     * Reset Luxon's global caches. Should only be necessary in testing scenarios.
     * @return {void}
     */
    static resetCaches() {
      Locale.resetCache(), IANAZone.resetCache(), DateTime.resetCache(), resetDigitRegexCache();
    }
  }, Invalid = class {
    constructor(reason, explanation) {
      this.reason = reason, this.explanation = explanation;
    }
    toMessage() {
      return this.explanation ? `${this.reason}: ${this.explanation}` : this.reason;
    }
  }, nonLeapLadder = [0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334], leapLadder = [0, 31, 60, 91, 121, 152, 182, 213, 244, 274, 305, 335];
  function unitOutOfRange(unit, value) {
    return new Invalid(
      "unit out of range",
      `you specified ${value} (of type ${typeof value}) as a ${unit}, which is invalid`
    );
  }
  function dayOfWeek(year, month, day) {
    let d = new Date(Date.UTC(year, month - 1, day));
    year < 100 && year >= 0 && d.setUTCFullYear(d.getUTCFullYear() - 1900);
    let js = d.getUTCDay();
    return js === 0 ? 7 : js;
  }
  function computeOrdinal(year, month, day) {
    return day + (isLeapYear(year) ? leapLadder : nonLeapLadder)[month - 1];
  }
  function uncomputeOrdinal(year, ordinal) {
    let table = isLeapYear(year) ? leapLadder : nonLeapLadder, month0 = table.findIndex((i) => i < ordinal), day = ordinal - table[month0];
    return { month: month0 + 1, day };
  }
  function isoWeekdayToLocal(isoWeekday, startOfWeek) {
    return (isoWeekday - startOfWeek + 7) % 7 + 1;
  }
  function gregorianToWeek(gregObj, minDaysInFirstWeek = 4, startOfWeek = 1) {
    let { year, month, day } = gregObj, ordinal = computeOrdinal(year, month, day), weekday = isoWeekdayToLocal(dayOfWeek(year, month, day), startOfWeek), weekNumber = Math.floor((ordinal - weekday + 14 - minDaysInFirstWeek) / 7), weekYear;
    return weekNumber < 1 ? (weekYear = year - 1, weekNumber = weeksInWeekYear(weekYear, minDaysInFirstWeek, startOfWeek)) : weekNumber > weeksInWeekYear(year, minDaysInFirstWeek, startOfWeek) ? (weekYear = year + 1, weekNumber = 1) : weekYear = year, { weekYear, weekNumber, weekday, ...timeObject(gregObj) };
  }
  function weekToGregorian(weekData, minDaysInFirstWeek = 4, startOfWeek = 1) {
    let { weekYear, weekNumber, weekday } = weekData, weekdayOfJan4 = isoWeekdayToLocal(dayOfWeek(weekYear, 1, minDaysInFirstWeek), startOfWeek), yearInDays = daysInYear(weekYear), ordinal = weekNumber * 7 + weekday - weekdayOfJan4 - 7 + minDaysInFirstWeek, year;
    ordinal < 1 ? (year = weekYear - 1, ordinal += daysInYear(year)) : ordinal > yearInDays ? (year = weekYear + 1, ordinal -= daysInYear(weekYear)) : year = weekYear;
    let { month, day } = uncomputeOrdinal(year, ordinal);
    return { year, month, day, ...timeObject(weekData) };
  }
  function gregorianToOrdinal(gregData) {
    let { year, month, day } = gregData, ordinal = computeOrdinal(year, month, day);
    return { year, ordinal, ...timeObject(gregData) };
  }
  function ordinalToGregorian(ordinalData) {
    let { year, ordinal } = ordinalData, { month, day } = uncomputeOrdinal(year, ordinal);
    return { year, month, day, ...timeObject(ordinalData) };
  }
  function usesLocalWeekValues(obj, loc) {
    if (!isUndefined(obj.localWeekday) || !isUndefined(obj.localWeekNumber) || !isUndefined(obj.localWeekYear)) {
      if (!isUndefined(obj.weekday) || !isUndefined(obj.weekNumber) || !isUndefined(obj.weekYear))
        throw new ConflictingSpecificationError(
          "Cannot mix locale-based week fields with ISO-based week fields"
        );
      return isUndefined(obj.localWeekday) || (obj.weekday = obj.localWeekday), isUndefined(obj.localWeekNumber) || (obj.weekNumber = obj.localWeekNumber), isUndefined(obj.localWeekYear) || (obj.weekYear = obj.localWeekYear), delete obj.localWeekday, delete obj.localWeekNumber, delete obj.localWeekYear, {
        minDaysInFirstWeek: loc.getMinDaysInFirstWeek(),
        startOfWeek: loc.getStartOfWeek()
      };
    } else
      return { minDaysInFirstWeek: 4, startOfWeek: 1 };
  }
  function hasInvalidWeekData(obj, minDaysInFirstWeek = 4, startOfWeek = 1) {
    let validYear = isInteger(obj.weekYear), validWeek = integerBetween(
      obj.weekNumber,
      1,
      weeksInWeekYear(obj.weekYear, minDaysInFirstWeek, startOfWeek)
    ), validWeekday = integerBetween(obj.weekday, 1, 7);
    return validYear ? validWeek ? validWeekday ? !1 : unitOutOfRange("weekday", obj.weekday) : unitOutOfRange("week", obj.weekNumber) : unitOutOfRange("weekYear", obj.weekYear);
  }
  function hasInvalidOrdinalData(obj) {
    let validYear = isInteger(obj.year), validOrdinal = integerBetween(obj.ordinal, 1, daysInYear(obj.year));
    return validYear ? validOrdinal ? !1 : unitOutOfRange("ordinal", obj.ordinal) : unitOutOfRange("year", obj.year);
  }
  function hasInvalidGregorianData(obj) {
    let validYear = isInteger(obj.year), validMonth = integerBetween(obj.month, 1, 12), validDay = integerBetween(obj.day, 1, daysInMonth(obj.year, obj.month));
    return validYear ? validMonth ? validDay ? !1 : unitOutOfRange("day", obj.day) : unitOutOfRange("month", obj.month) : unitOutOfRange("year", obj.year);
  }
  function hasInvalidTimeData(obj) {
    let { hour, minute, second, millisecond } = obj, validHour = integerBetween(hour, 0, 23) || hour === 24 && minute === 0 && second === 0 && millisecond === 0, validMinute = integerBetween(minute, 0, 59), validSecond = integerBetween(second, 0, 59), validMillisecond = integerBetween(millisecond, 0, 999);
    return validHour ? validMinute ? validSecond ? validMillisecond ? !1 : unitOutOfRange("millisecond", millisecond) : unitOutOfRange("second", second) : unitOutOfRange("minute", minute) : unitOutOfRange("hour", hour);
  }
  function isUndefined(o) {
    return typeof o > "u";
  }
  function isNumber(o) {
    return typeof o == "number";
  }
  function isInteger(o) {
    return typeof o == "number" && o % 1 === 0;
  }
  function isString(o) {
    return typeof o == "string";
  }
  function isDate(o) {
    return Object.prototype.toString.call(o) === "[object Date]";
  }
  function hasRelative() {
    try {
      return typeof Intl < "u" && !!Intl.RelativeTimeFormat;
    } catch {
      return !1;
    }
  }
  function hasLocaleWeekInfo() {
    try {
      return typeof Intl < "u" && !!Intl.Locale && ("weekInfo" in Intl.Locale.prototype || "getWeekInfo" in Intl.Locale.prototype);
    } catch {
      return !1;
    }
  }
  function maybeArray(thing) {
    return Array.isArray(thing) ? thing : [thing];
  }
  function bestBy(arr, by, compare) {
    if (arr.length !== 0)
      return arr.reduce((best, next) => {
        let pair = [by(next), next];
        return best && compare(best[0], pair[0]) === best[0] ? best : pair;
      }, null)[1];
  }
  function pick(obj, keys) {
    return keys.reduce((a, k) => (a[k] = obj[k], a), {});
  }
  function hasOwnProperty(obj, prop) {
    return Object.prototype.hasOwnProperty.call(obj, prop);
  }
  function validateWeekSettings(settings) {
    if (settings == null)
      return null;
    if (typeof settings != "object")
      throw new InvalidArgumentError("Week settings must be an object");
    if (!integerBetween(settings.firstDay, 1, 7) || !integerBetween(settings.minimalDays, 1, 7) || !Array.isArray(settings.weekend) || settings.weekend.some((v) => !integerBetween(v, 1, 7)))
      throw new InvalidArgumentError("Invalid week settings");
    return {
      firstDay: settings.firstDay,
      minimalDays: settings.minimalDays,
      weekend: Array.from(settings.weekend)
    };
  }
  function integerBetween(thing, bottom, top) {
    return isInteger(thing) && thing >= bottom && thing <= top;
  }
  function floorMod(x, n2) {
    return x - n2 * Math.floor(x / n2);
  }
  function padStart(input, n2 = 2) {
    let isNeg = input < 0, padded;
    return isNeg ? padded = "-" + ("" + -input).padStart(n2, "0") : padded = ("" + input).padStart(n2, "0"), padded;
  }
  function parseInteger(string) {
    if (!(isUndefined(string) || string === null || string === ""))
      return parseInt(string, 10);
  }
  function parseFloating(string) {
    if (!(isUndefined(string) || string === null || string === ""))
      return parseFloat(string);
  }
  function parseMillis(fraction) {
    if (!(isUndefined(fraction) || fraction === null || fraction === "")) {
      let f = parseFloat("0." + fraction) * 1e3;
      return Math.floor(f);
    }
  }
  function roundTo(number, digits, rounding = "round") {
    let factor = 10 ** digits;
    switch (rounding) {
      case "expand":
        return number > 0 ? Math.ceil(number * factor) / factor : Math.floor(number * factor) / factor;
      case "trunc":
        return Math.trunc(number * factor) / factor;
      case "round":
        return Math.round(number * factor) / factor;
      case "floor":
        return Math.floor(number * factor) / factor;
      case "ceil":
        return Math.ceil(number * factor) / factor;
      default:
        throw new RangeError(`Value rounding ${rounding} is out of range`);
    }
  }
  function isLeapYear(year) {
    return year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
  }
  function daysInYear(year) {
    return isLeapYear(year) ? 366 : 365;
  }
  function daysInMonth(year, month) {
    let modMonth = floorMod(month - 1, 12) + 1, modYear = year + (month - modMonth) / 12;
    return modMonth === 2 ? isLeapYear(modYear) ? 29 : 28 : [31, null, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31][modMonth - 1];
  }
  function objToLocalTS(obj) {
    let d = Date.UTC(
      obj.year,
      obj.month - 1,
      obj.day,
      obj.hour,
      obj.minute,
      obj.second,
      obj.millisecond
    );
    return obj.year < 100 && obj.year >= 0 && (d = new Date(d), d.setUTCFullYear(obj.year, obj.month - 1, obj.day)), +d;
  }
  function firstWeekOffset(year, minDaysInFirstWeek, startOfWeek) {
    return -isoWeekdayToLocal(dayOfWeek(year, 1, minDaysInFirstWeek), startOfWeek) + minDaysInFirstWeek - 1;
  }
  function weeksInWeekYear(weekYear, minDaysInFirstWeek = 4, startOfWeek = 1) {
    let weekOffset = firstWeekOffset(weekYear, minDaysInFirstWeek, startOfWeek), weekOffsetNext = firstWeekOffset(weekYear + 1, minDaysInFirstWeek, startOfWeek);
    return (daysInYear(weekYear) - weekOffset + weekOffsetNext) / 7;
  }
  function untruncateYear(year) {
    return year > 99 ? year : year > Settings.twoDigitCutoffYear ? 1900 + year : 2e3 + year;
  }
  function parseZoneInfo(ts, offsetFormat, locale, timeZone = null) {
    let date = new Date(ts), intlOpts = {
      hourCycle: "h23",
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit"
    };
    timeZone && (intlOpts.timeZone = timeZone);
    let modified = { timeZoneName: offsetFormat, ...intlOpts }, parsed = new Intl.DateTimeFormat(locale, modified).formatToParts(date).find((m) => m.type.toLowerCase() === "timezonename");
    return parsed ? parsed.value : null;
  }
  function signedOffset(offHourStr, offMinuteStr) {
    let offHour = parseInt(offHourStr, 10);
    Number.isNaN(offHour) && (offHour = 0);
    let offMin = parseInt(offMinuteStr, 10) || 0, offMinSigned = offHour < 0 || Object.is(offHour, -0) ? -offMin : offMin;
    return offHour * 60 + offMinSigned;
  }
  function asNumber(value) {
    let numericValue = Number(value);
    if (typeof value == "boolean" || value === "" || !Number.isFinite(numericValue))
      throw new InvalidArgumentError(`Invalid unit value ${value}`);
    return numericValue;
  }
  function normalizeObject(obj, normalizer) {
    let normalized = {};
    for (let u in obj)
      if (hasOwnProperty(obj, u)) {
        let v = obj[u];
        if (v == null) continue;
        normalized[normalizer(u)] = asNumber(v);
      }
    return normalized;
  }
  function formatOffset(offset2, format) {
    let hours = Math.trunc(Math.abs(offset2 / 60)), minutes = Math.trunc(Math.abs(offset2 % 60)), sign = offset2 >= 0 ? "+" : "-";
    switch (format) {
      case "short":
        return `${sign}${padStart(hours, 2)}:${padStart(minutes, 2)}`;
      case "narrow":
        return `${sign}${hours}${minutes > 0 ? `:${minutes}` : ""}`;
      case "techie":
        return `${sign}${padStart(hours, 2)}${padStart(minutes, 2)}`;
      default:
        throw new RangeError(`Value format ${format} is out of range for property format`);
    }
  }
  function timeObject(obj) {
    return pick(obj, ["hour", "minute", "second", "millisecond"]);
  }
  var monthsLong = [
    "January",
    "February",
    "March",
    "April",
    "May",
    "June",
    "July",
    "August",
    "September",
    "October",
    "November",
    "December"
  ], monthsShort = [
    "Jan",
    "Feb",
    "Mar",
    "Apr",
    "May",
    "Jun",
    "Jul",
    "Aug",
    "Sep",
    "Oct",
    "Nov",
    "Dec"
  ], monthsNarrow = ["J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D"];
  function months(length) {
    switch (length) {
      case "narrow":
        return [...monthsNarrow];
      case "short":
        return [...monthsShort];
      case "long":
        return [...monthsLong];
      case "numeric":
        return ["1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12"];
      case "2-digit":
        return ["01", "02", "03", "04", "05", "06", "07", "08", "09", "10", "11", "12"];
      default:
        return null;
    }
  }
  var weekdaysLong = [
    "Monday",
    "Tuesday",
    "Wednesday",
    "Thursday",
    "Friday",
    "Saturday",
    "Sunday"
  ], weekdaysShort = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"], weekdaysNarrow = ["M", "T", "W", "T", "F", "S", "S"];
  function weekdays(length) {
    switch (length) {
      case "narrow":
        return [...weekdaysNarrow];
      case "short":
        return [...weekdaysShort];
      case "long":
        return [...weekdaysLong];
      case "numeric":
        return ["1", "2", "3", "4", "5", "6", "7"];
      default:
        return null;
    }
  }
  var meridiems = ["AM", "PM"], erasLong = ["Before Christ", "Anno Domini"], erasShort = ["BC", "AD"], erasNarrow = ["B", "A"];
  function eras(length) {
    switch (length) {
      case "narrow":
        return [...erasNarrow];
      case "short":
        return [...erasShort];
      case "long":
        return [...erasLong];
      default:
        return null;
    }
  }
  function meridiemForDateTime(dt) {
    return meridiems[dt.hour < 12 ? 0 : 1];
  }
  function weekdayForDateTime(dt, length) {
    return weekdays(length)[dt.weekday - 1];
  }
  function monthForDateTime(dt, length) {
    return months(length)[dt.month - 1];
  }
  function eraForDateTime(dt, length) {
    return eras(length)[dt.year < 0 ? 0 : 1];
  }
  function formatRelativeTime(unit, count, numeric = "always", narrow = !1) {
    let units = {
      years: ["year", "yr."],
      quarters: ["quarter", "qtr."],
      months: ["month", "mo."],
      weeks: ["week", "wk."],
      days: ["day", "day", "days"],
      hours: ["hour", "hr."],
      minutes: ["minute", "min."],
      seconds: ["second", "sec."]
    }, lastable = ["hours", "minutes", "seconds"].indexOf(unit) === -1;
    if (numeric === "auto" && lastable) {
      let isDay = unit === "days";
      switch (count) {
        case 1:
          return isDay ? "tomorrow" : `next ${units[unit][0]}`;
        case -1:
          return isDay ? "yesterday" : `last ${units[unit][0]}`;
        case 0:
          return isDay ? "today" : `this ${units[unit][0]}`;
      }
    }
    let isInPast = Object.is(count, -0) || count < 0, fmtValue = Math.abs(count), singular = fmtValue === 1, lilUnits = units[unit], fmtUnit = narrow ? singular ? lilUnits[1] : lilUnits[2] || lilUnits[1] : singular ? units[unit][0] : unit;
    return isInPast ? `${fmtValue} ${fmtUnit} ago` : `in ${fmtValue} ${fmtUnit}`;
  }
  function stringifyTokens(splits, tokenToString) {
    let s2 = "";
    for (let token of splits)
      token.literal ? s2 += token.val : s2 += tokenToString(token.val);
    return s2;
  }
  var macroTokenToFormatOpts = {
    D: DATE_SHORT,
    DD: DATE_MED,
    DDD: DATE_FULL,
    DDDD: DATE_HUGE,
    t: TIME_SIMPLE,
    tt: TIME_WITH_SECONDS,
    ttt: TIME_WITH_SHORT_OFFSET,
    tttt: TIME_WITH_LONG_OFFSET,
    T: TIME_24_SIMPLE,
    TT: TIME_24_WITH_SECONDS,
    TTT: TIME_24_WITH_SHORT_OFFSET,
    TTTT: TIME_24_WITH_LONG_OFFSET,
    f: DATETIME_SHORT,
    ff: DATETIME_MED,
    fff: DATETIME_FULL,
    ffff: DATETIME_HUGE,
    F: DATETIME_SHORT_WITH_SECONDS,
    FF: DATETIME_MED_WITH_SECONDS,
    FFF: DATETIME_FULL_WITH_SECONDS,
    FFFF: DATETIME_HUGE_WITH_SECONDS
  }, Formatter = class _Formatter {
    static create(locale, opts = {}) {
      return new _Formatter(locale, opts);
    }
    static parseFormat(fmt) {
      let current = null, currentFull = "", bracketed = !1, splits = [];
      for (let i = 0; i < fmt.length; i++) {
        let c = fmt.charAt(i);
        c === "'" ? ((currentFull.length > 0 || bracketed) && splits.push({
          literal: bracketed || /^\s+$/.test(currentFull),
          val: currentFull === "" ? "'" : currentFull
        }), current = null, currentFull = "", bracketed = !bracketed) : bracketed || c === current ? currentFull += c : (currentFull.length > 0 && splits.push({ literal: /^\s+$/.test(currentFull), val: currentFull }), currentFull = c, current = c);
      }
      return currentFull.length > 0 && splits.push({ literal: bracketed || /^\s+$/.test(currentFull), val: currentFull }), splits;
    }
    static macroTokenToFormatOpts(token) {
      return macroTokenToFormatOpts[token];
    }
    constructor(locale, formatOpts) {
      this.opts = formatOpts, this.loc = locale, this.systemLoc = null;
    }
    formatWithSystemDefault(dt, opts) {
      return this.systemLoc === null && (this.systemLoc = this.loc.redefaultToSystem()), this.systemLoc.dtFormatter(dt, { ...this.opts, ...opts }).format();
    }
    dtFormatter(dt, opts = {}) {
      return this.loc.dtFormatter(dt, { ...this.opts, ...opts });
    }
    formatDateTime(dt, opts) {
      return this.dtFormatter(dt, opts).format();
    }
    formatDateTimeParts(dt, opts) {
      return this.dtFormatter(dt, opts).formatToParts();
    }
    formatInterval(interval, opts) {
      return this.dtFormatter(interval.start, opts).dtf.formatRange(interval.start.toJSDate(), interval.end.toJSDate());
    }
    resolvedOptions(dt, opts) {
      return this.dtFormatter(dt, opts).resolvedOptions();
    }
    num(n2, p = 0, signDisplay = void 0) {
      if (this.opts.forceSimple)
        return padStart(n2, p);
      let opts = { ...this.opts };
      return p > 0 && (opts.padTo = p), signDisplay && (opts.signDisplay = signDisplay), this.loc.numberFormatter(opts).format(n2);
    }
    formatDateTimeFromString(dt, fmt) {
      let knownEnglish = this.loc.listingMode() === "en", useDateTimeFormatter = this.loc.outputCalendar && this.loc.outputCalendar !== "gregory", string = (opts, extract) => this.loc.extract(dt, opts, extract), formatOffset2 = (opts) => dt.isOffsetFixed && dt.offset === 0 && opts.allowZ ? "Z" : dt.isValid ? dt.zone.formatOffset(dt.ts, opts.format) : "", meridiem = () => knownEnglish ? meridiemForDateTime(dt) : string({ hour: "numeric", hourCycle: "h12" }, "dayperiod"), month = (length, standalone) => knownEnglish ? monthForDateTime(dt, length) : string(standalone ? { month: length } : { month: length, day: "numeric" }, "month"), weekday = (length, standalone) => knownEnglish ? weekdayForDateTime(dt, length) : string(
        standalone ? { weekday: length } : { weekday: length, month: "long", day: "numeric" },
        "weekday"
      ), maybeMacro = (token) => {
        let formatOpts = _Formatter.macroTokenToFormatOpts(token);
        return formatOpts ? this.formatWithSystemDefault(dt, formatOpts) : token;
      }, era = (length) => knownEnglish ? eraForDateTime(dt, length) : string({ era: length }, "era"), tokenToString = (token) => {
        switch (token) {
          // ms
          case "S":
            return this.num(dt.millisecond);
          case "u":
          // falls through
          case "SSS":
            return this.num(dt.millisecond, 3);
          // seconds
          case "s":
            return this.num(dt.second);
          case "ss":
            return this.num(dt.second, 2);
          // fractional seconds
          case "uu":
            return this.num(Math.floor(dt.millisecond / 10), 2);
          case "uuu":
            return this.num(Math.floor(dt.millisecond / 100));
          // minutes
          case "m":
            return this.num(dt.minute);
          case "mm":
            return this.num(dt.minute, 2);
          // hours
          case "h":
            return this.num(dt.hour % 12 === 0 ? 12 : dt.hour % 12);
          case "hh":
            return this.num(dt.hour % 12 === 0 ? 12 : dt.hour % 12, 2);
          case "H":
            return this.num(dt.hour);
          case "HH":
            return this.num(dt.hour, 2);
          // offset
          case "Z":
            return formatOffset2({ format: "narrow", allowZ: this.opts.allowZ });
          case "ZZ":
            return formatOffset2({ format: "short", allowZ: this.opts.allowZ });
          case "ZZZ":
            return formatOffset2({ format: "techie", allowZ: this.opts.allowZ });
          case "ZZZZ":
            return dt.zone.offsetName(dt.ts, { format: "short", locale: this.loc.locale });
          case "ZZZZZ":
            return dt.zone.offsetName(dt.ts, { format: "long", locale: this.loc.locale });
          // zone
          case "z":
            return dt.zoneName;
          // meridiems
          case "a":
            return meridiem();
          // dates
          case "d":
            return useDateTimeFormatter ? string({ day: "numeric" }, "day") : this.num(dt.day);
          case "dd":
            return useDateTimeFormatter ? string({ day: "2-digit" }, "day") : this.num(dt.day, 2);
          // weekdays - standalone
          case "c":
            return this.num(dt.weekday);
          case "ccc":
            return weekday("short", !0);
          case "cccc":
            return weekday("long", !0);
          case "ccccc":
            return weekday("narrow", !0);
          // weekdays - format
          case "E":
            return this.num(dt.weekday);
          case "EEE":
            return weekday("short", !1);
          case "EEEE":
            return weekday("long", !1);
          case "EEEEE":
            return weekday("narrow", !1);
          // months - standalone
          case "L":
            return useDateTimeFormatter ? string({ month: "numeric", day: "numeric" }, "month") : this.num(dt.month);
          case "LL":
            return useDateTimeFormatter ? string({ month: "2-digit", day: "numeric" }, "month") : this.num(dt.month, 2);
          case "LLL":
            return month("short", !0);
          case "LLLL":
            return month("long", !0);
          case "LLLLL":
            return month("narrow", !0);
          // months - format
          case "M":
            return useDateTimeFormatter ? string({ month: "numeric" }, "month") : this.num(dt.month);
          case "MM":
            return useDateTimeFormatter ? string({ month: "2-digit" }, "month") : this.num(dt.month, 2);
          case "MMM":
            return month("short", !1);
          case "MMMM":
            return month("long", !1);
          case "MMMMM":
            return month("narrow", !1);
          // years
          case "y":
            return useDateTimeFormatter ? string({ year: "numeric" }, "year") : this.num(dt.year);
          case "yy":
            return useDateTimeFormatter ? string({ year: "2-digit" }, "year") : this.num(dt.year.toString().slice(-2), 2);
          case "yyyy":
            return useDateTimeFormatter ? string({ year: "numeric" }, "year") : this.num(dt.year, 4);
          case "yyyyyy":
            return useDateTimeFormatter ? string({ year: "numeric" }, "year") : this.num(dt.year, 6);
          // eras
          case "G":
            return era("short");
          case "GG":
            return era("long");
          case "GGGGG":
            return era("narrow");
          case "kk":
            return this.num(dt.weekYear.toString().slice(-2), 2);
          case "kkkk":
            return this.num(dt.weekYear, 4);
          case "W":
            return this.num(dt.weekNumber);
          case "WW":
            return this.num(dt.weekNumber, 2);
          case "n":
            return this.num(dt.localWeekNumber);
          case "nn":
            return this.num(dt.localWeekNumber, 2);
          case "ii":
            return this.num(dt.localWeekYear.toString().slice(-2), 2);
          case "iiii":
            return this.num(dt.localWeekYear, 4);
          case "o":
            return this.num(dt.ordinal);
          case "ooo":
            return this.num(dt.ordinal, 3);
          case "q":
            return this.num(dt.quarter);
          case "qq":
            return this.num(dt.quarter, 2);
          case "X":
            return this.num(Math.floor(dt.ts / 1e3));
          case "x":
            return this.num(dt.ts);
          default:
            return maybeMacro(token);
        }
      };
      return stringifyTokens(_Formatter.parseFormat(fmt), tokenToString);
    }
    formatDurationFromString(dur, fmt) {
      let invertLargest = this.opts.signMode === "negativeLargestOnly" ? -1 : 1, tokenToField = (token) => {
        switch (token[0]) {
          case "S":
            return "milliseconds";
          case "s":
            return "seconds";
          case "m":
            return "minutes";
          case "h":
            return "hours";
          case "d":
            return "days";
          case "w":
            return "weeks";
          case "M":
            return "months";
          case "y":
            return "years";
          default:
            return null;
        }
      }, tokenToString = (lildur, info) => (token) => {
        let mapped = tokenToField(token);
        if (mapped) {
          let inversionFactor = info.isNegativeDuration && mapped !== info.largestUnit ? invertLargest : 1, signDisplay;
          return this.opts.signMode === "negativeLargestOnly" && mapped !== info.largestUnit ? signDisplay = "never" : this.opts.signMode === "all" ? signDisplay = "always" : signDisplay = "auto", this.num(lildur.get(mapped) * inversionFactor, token.length, signDisplay);
        } else
          return token;
      }, tokens = _Formatter.parseFormat(fmt), realTokens = tokens.reduce(
        (found, { literal, val }) => literal ? found : found.concat(val),
        []
      ), collapsed = dur.shiftTo(...realTokens.map(tokenToField).filter((t2) => t2)), durationInfo = {
        isNegativeDuration: collapsed < 0,
        // this relies on "collapsed" being based on "shiftTo", which builds up the object
        // in order
        largestUnit: Object.keys(collapsed.values)[0]
      };
      return stringifyTokens(tokens, tokenToString(collapsed, durationInfo));
    }
  }, ianaRegex = /[A-Za-z_+-]{1,256}(?::?\/[A-Za-z0-9_+-]{1,256}(?:\/[A-Za-z0-9_+-]{1,256})?)?/;
  function combineRegexes(...regexes) {
    let full = regexes.reduce((f, r) => f + r.source, "");
    return RegExp(`^${full}$`);
  }
  function combineExtractors(...extractors) {
    return (m) => extractors.reduce(
      ([mergedVals, mergedZone, cursor], ex) => {
        let [val, zone, next] = ex(m, cursor);
        return [{ ...mergedVals, ...val }, zone || mergedZone, next];
      },
      [{}, null, 1]
    ).slice(0, 2);
  }
  function parse(s2, ...patterns) {
    if (s2 == null)
      return [null, null];
    for (let [regex, extractor] of patterns) {
      let m = regex.exec(s2);
      if (m)
        return extractor(m);
    }
    return [null, null];
  }
  function simpleParse(...keys) {
    return (match2, cursor) => {
      let ret = {}, i;
      for (i = 0; i < keys.length; i++)
        ret[keys[i]] = parseInteger(match2[cursor + i]);
      return [ret, null, cursor + i];
    };
  }
  var offsetRegex = /(?:([Zz])|([+-]\d\d)(?::?(\d\d))?)/, isoExtendedZone = `(?:${offsetRegex.source}?(?:\\[(${ianaRegex.source})\\])?)?`, isoTimeBaseRegex = /(\d\d)(?::?(\d\d)(?::?(\d\d)(?:[.,](\d{1,30}))?)?)?/, isoTimeRegex = RegExp(`${isoTimeBaseRegex.source}${isoExtendedZone}`), isoTimeExtensionRegex = RegExp(`(?:[Tt]${isoTimeRegex.source})?`), isoYmdRegex = /([+-]\d{6}|\d{4})(?:-?(\d\d)(?:-?(\d\d))?)?/, isoWeekRegex = /(\d{4})-?W(\d\d)(?:-?(\d))?/, isoOrdinalRegex = /(\d{4})-?(\d{3})/, extractISOWeekData = simpleParse("weekYear", "weekNumber", "weekDay"), extractISOOrdinalData = simpleParse("year", "ordinal"), sqlYmdRegex = /(\d{4})-(\d\d)-(\d\d)/, sqlTimeRegex = RegExp(
    `${isoTimeBaseRegex.source} ?(?:${offsetRegex.source}|(${ianaRegex.source}))?`
  ), sqlTimeExtensionRegex = RegExp(`(?: ${sqlTimeRegex.source})?`);
  function int(match2, pos2, fallback) {
    let m = match2[pos2];
    return isUndefined(m) ? fallback : parseInteger(m);
  }
  function extractISOYmd(match2, cursor) {
    return [{
      year: int(match2, cursor),
      month: int(match2, cursor + 1, 1),
      day: int(match2, cursor + 2, 1)
    }, null, cursor + 3];
  }
  function extractISOTime(match2, cursor) {
    return [{
      hours: int(match2, cursor, 0),
      minutes: int(match2, cursor + 1, 0),
      seconds: int(match2, cursor + 2, 0),
      milliseconds: parseMillis(match2[cursor + 3])
    }, null, cursor + 4];
  }
  function extractISOOffset(match2, cursor) {
    let local = !match2[cursor] && !match2[cursor + 1], fullOffset = signedOffset(match2[cursor + 1], match2[cursor + 2]), zone = local ? null : FixedOffsetZone.instance(fullOffset);
    return [{}, zone, cursor + 3];
  }
  function extractIANAZone(match2, cursor) {
    let zone = match2[cursor] ? IANAZone.create(match2[cursor]) : null;
    return [{}, zone, cursor + 1];
  }
  var isoTimeOnly = RegExp(`^T?${isoTimeBaseRegex.source}$`), isoDuration = /^-?P(?:(?:(-?\d{1,20}(?:\.\d{1,20})?)Y)?(?:(-?\d{1,20}(?:\.\d{1,20})?)M)?(?:(-?\d{1,20}(?:\.\d{1,20})?)W)?(?:(-?\d{1,20}(?:\.\d{1,20})?)D)?(?:T(?:(-?\d{1,20}(?:\.\d{1,20})?)H)?(?:(-?\d{1,20}(?:\.\d{1,20})?)M)?(?:(-?\d{1,20})(?:[.,](-?\d{1,20}))?S)?)?)$/;
  function extractISODuration(match2) {
    let [s2, yearStr, monthStr, weekStr, dayStr, hourStr, minuteStr, secondStr, millisecondsStr] = match2, hasNegativePrefix = s2[0] === "-", negativeSeconds = secondStr && secondStr[0] === "-", maybeNegate = (num2, force = !1) => num2 !== void 0 && (force || num2 && hasNegativePrefix) ? -num2 : num2;
    return [
      {
        years: maybeNegate(parseFloating(yearStr)),
        months: maybeNegate(parseFloating(monthStr)),
        weeks: maybeNegate(parseFloating(weekStr)),
        days: maybeNegate(parseFloating(dayStr)),
        hours: maybeNegate(parseFloating(hourStr)),
        minutes: maybeNegate(parseFloating(minuteStr)),
        seconds: maybeNegate(parseFloating(secondStr), secondStr === "-0"),
        milliseconds: maybeNegate(parseMillis(millisecondsStr), negativeSeconds)
      }
    ];
  }
  var obsOffsets = {
    GMT: 0,
    EDT: -240,
    EST: -300,
    CDT: -300,
    CST: -360,
    MDT: -360,
    MST: -420,
    PDT: -420,
    PST: -480
  };
  function fromStrings(weekdayStr, yearStr, monthStr, dayStr, hourStr, minuteStr, secondStr) {
    let result = {
      year: yearStr.length === 2 ? untruncateYear(parseInteger(yearStr)) : parseInteger(yearStr),
      month: monthsShort.indexOf(monthStr) + 1,
      day: parseInteger(dayStr),
      hour: parseInteger(hourStr),
      minute: parseInteger(minuteStr)
    };
    return secondStr && (result.second = parseInteger(secondStr)), weekdayStr && (result.weekday = weekdayStr.length > 3 ? weekdaysLong.indexOf(weekdayStr) + 1 : weekdaysShort.indexOf(weekdayStr) + 1), result;
  }
  var rfc2822 = /^(?:(Mon|Tue|Wed|Thu|Fri|Sat|Sun),\s)?(\d{1,2})\s(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\s(\d{2,4})\s(\d\d):(\d\d)(?::(\d\d))?\s(?:(UT|GMT|[ECMP][SD]T)|([Zz])|(?:([+-]\d\d)(\d\d)))$/;
  function extractRFC2822(match2) {
    let [
      ,
      weekdayStr,
      dayStr,
      monthStr,
      yearStr,
      hourStr,
      minuteStr,
      secondStr,
      obsOffset,
      milOffset,
      offHourStr,
      offMinuteStr
    ] = match2, result = fromStrings(weekdayStr, yearStr, monthStr, dayStr, hourStr, minuteStr, secondStr), offset2;
    return obsOffset ? offset2 = obsOffsets[obsOffset] : milOffset ? offset2 = 0 : offset2 = signedOffset(offHourStr, offMinuteStr), [result, new FixedOffsetZone(offset2)];
  }
  function preprocessRFC2822(s2) {
    return s2.replace(/\([^()]*\)|[\n\t]/g, " ").replace(/(\s\s+)/g, " ").trim();
  }
  var rfc1123 = /^(Mon|Tue|Wed|Thu|Fri|Sat|Sun), (\d\d) (Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec) (\d{4}) (\d\d):(\d\d):(\d\d) GMT$/, rfc850 = /^(Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday), (\d\d)-(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)-(\d\d) (\d\d):(\d\d):(\d\d) GMT$/, ascii = /^(Mon|Tue|Wed|Thu|Fri|Sat|Sun) (Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec) ( \d|\d\d) (\d\d):(\d\d):(\d\d) (\d{4})$/;
  function extractRFC1123Or850(match2) {
    let [, weekdayStr, dayStr, monthStr, yearStr, hourStr, minuteStr, secondStr] = match2;
    return [fromStrings(weekdayStr, yearStr, monthStr, dayStr, hourStr, minuteStr, secondStr), FixedOffsetZone.utcInstance];
  }
  function extractASCII(match2) {
    let [, weekdayStr, monthStr, dayStr, hourStr, minuteStr, secondStr, yearStr] = match2;
    return [fromStrings(weekdayStr, yearStr, monthStr, dayStr, hourStr, minuteStr, secondStr), FixedOffsetZone.utcInstance];
  }
  var isoYmdWithTimeExtensionRegex = combineRegexes(isoYmdRegex, isoTimeExtensionRegex), isoWeekWithTimeExtensionRegex = combineRegexes(isoWeekRegex, isoTimeExtensionRegex), isoOrdinalWithTimeExtensionRegex = combineRegexes(isoOrdinalRegex, isoTimeExtensionRegex), isoTimeCombinedRegex = combineRegexes(isoTimeRegex), extractISOYmdTimeAndOffset = combineExtractors(
    extractISOYmd,
    extractISOTime,
    extractISOOffset,
    extractIANAZone
  ), extractISOWeekTimeAndOffset = combineExtractors(
    extractISOWeekData,
    extractISOTime,
    extractISOOffset,
    extractIANAZone
  ), extractISOOrdinalDateAndTime = combineExtractors(
    extractISOOrdinalData,
    extractISOTime,
    extractISOOffset,
    extractIANAZone
  ), extractISOTimeAndOffset = combineExtractors(
    extractISOTime,
    extractISOOffset,
    extractIANAZone
  );
  function parseISODate(s2) {
    return parse(
      s2,
      [isoYmdWithTimeExtensionRegex, extractISOYmdTimeAndOffset],
      [isoWeekWithTimeExtensionRegex, extractISOWeekTimeAndOffset],
      [isoOrdinalWithTimeExtensionRegex, extractISOOrdinalDateAndTime],
      [isoTimeCombinedRegex, extractISOTimeAndOffset]
    );
  }
  function parseRFC2822Date(s2) {
    return parse(preprocessRFC2822(s2), [rfc2822, extractRFC2822]);
  }
  function parseHTTPDate(s2) {
    return parse(
      s2,
      [rfc1123, extractRFC1123Or850],
      [rfc850, extractRFC1123Or850],
      [ascii, extractASCII]
    );
  }
  function parseISODuration(s2) {
    return parse(s2, [isoDuration, extractISODuration]);
  }
  var extractISOTimeOnly = combineExtractors(extractISOTime);
  function parseISOTimeOnly(s2) {
    return parse(s2, [isoTimeOnly, extractISOTimeOnly]);
  }
  var sqlYmdWithTimeExtensionRegex = combineRegexes(sqlYmdRegex, sqlTimeExtensionRegex), sqlTimeCombinedRegex = combineRegexes(sqlTimeRegex), extractISOTimeOffsetAndIANAZone = combineExtractors(
    extractISOTime,
    extractISOOffset,
    extractIANAZone
  );
  function parseSQL(s2) {
    return parse(
      s2,
      [sqlYmdWithTimeExtensionRegex, extractISOYmdTimeAndOffset],
      [sqlTimeCombinedRegex, extractISOTimeOffsetAndIANAZone]
    );
  }
  var INVALID$2 = "Invalid Duration", lowOrderMatrix = {
    weeks: {
      days: 7,
      hours: 168,
      minutes: 10080,
      seconds: 10080 * 60,
      milliseconds: 10080 * 60 * 1e3
    },
    days: {
      hours: 24,
      minutes: 1440,
      seconds: 1440 * 60,
      milliseconds: 1440 * 60 * 1e3
    },
    hours: { minutes: 60, seconds: 3600, milliseconds: 3600 * 1e3 },
    minutes: { seconds: 60, milliseconds: 60 * 1e3 },
    seconds: { milliseconds: 1e3 }
  }, casualMatrix = {
    years: {
      quarters: 4,
      months: 12,
      weeks: 52,
      days: 365,
      hours: 365 * 24,
      minutes: 365 * 24 * 60,
      seconds: 365 * 24 * 60 * 60,
      milliseconds: 365 * 24 * 60 * 60 * 1e3
    },
    quarters: {
      months: 3,
      weeks: 13,
      days: 91,
      hours: 2184,
      minutes: 2184 * 60,
      seconds: 2184 * 60 * 60,
      milliseconds: 2184 * 60 * 60 * 1e3
    },
    months: {
      weeks: 4,
      days: 30,
      hours: 720,
      minutes: 720 * 60,
      seconds: 720 * 60 * 60,
      milliseconds: 720 * 60 * 60 * 1e3
    },
    ...lowOrderMatrix
  }, daysInYearAccurate = 146097 / 400, daysInMonthAccurate = 146097 / 4800, accurateMatrix = {
    years: {
      quarters: 4,
      months: 12,
      weeks: daysInYearAccurate / 7,
      days: daysInYearAccurate,
      hours: daysInYearAccurate * 24,
      minutes: daysInYearAccurate * 24 * 60,
      seconds: daysInYearAccurate * 24 * 60 * 60,
      milliseconds: daysInYearAccurate * 24 * 60 * 60 * 1e3
    },
    quarters: {
      months: 3,
      weeks: daysInYearAccurate / 28,
      days: daysInYearAccurate / 4,
      hours: daysInYearAccurate * 24 / 4,
      minutes: daysInYearAccurate * 24 * 60 / 4,
      seconds: daysInYearAccurate * 24 * 60 * 60 / 4,
      milliseconds: daysInYearAccurate * 24 * 60 * 60 * 1e3 / 4
    },
    months: {
      weeks: daysInMonthAccurate / 7,
      days: daysInMonthAccurate,
      hours: daysInMonthAccurate * 24,
      minutes: daysInMonthAccurate * 24 * 60,
      seconds: daysInMonthAccurate * 24 * 60 * 60,
      milliseconds: daysInMonthAccurate * 24 * 60 * 60 * 1e3
    },
    ...lowOrderMatrix
  }, orderedUnits$1 = [
    "years",
    "quarters",
    "months",
    "weeks",
    "days",
    "hours",
    "minutes",
    "seconds",
    "milliseconds"
  ], reverseUnits = orderedUnits$1.slice(0).reverse();
  function clone$1(dur, alts, clear = !1) {
    let conf = {
      values: clear ? alts.values : { ...dur.values, ...alts.values || {} },
      loc: dur.loc.clone(alts.loc),
      conversionAccuracy: alts.conversionAccuracy || dur.conversionAccuracy,
      matrix: alts.matrix || dur.matrix
    };
    return new Duration(conf);
  }
  function durationToMillis(matrix, vals) {
    let sum = vals.milliseconds ?? 0;
    for (let unit of reverseUnits.slice(1))
      vals[unit] && (sum += vals[unit] * matrix[unit].milliseconds);
    return sum;
  }
  function normalizeValues(matrix, vals) {
    let factor = durationToMillis(matrix, vals) < 0 ? -1 : 1;
    orderedUnits$1.reduceRight((previous, current) => {
      if (isUndefined(vals[current]))
        return previous;
      if (previous) {
        let previousVal = vals[previous] * factor, conv = matrix[current][previous], rollUp = Math.floor(previousVal / conv);
        vals[current] += rollUp * factor, vals[previous] -= rollUp * conv * factor;
      }
      return current;
    }, null), orderedUnits$1.reduce((previous, current) => {
      if (isUndefined(vals[current]))
        return previous;
      if (previous) {
        let fraction = vals[previous] % 1;
        vals[previous] -= fraction, vals[current] += fraction * matrix[previous][current];
      }
      return current;
    }, null);
  }
  function removeZeroes(vals) {
    let newVals = {};
    for (let [key, value] of Object.entries(vals))
      value !== 0 && (newVals[key] = value);
    return newVals;
  }
  var Duration = class _Duration {
    /**
     * @private
     */
    constructor(config) {
      let accurate = config.conversionAccuracy === "longterm" || !1, matrix = accurate ? accurateMatrix : casualMatrix;
      config.matrix && (matrix = config.matrix), this.values = config.values, this.loc = config.loc || Locale.create(), this.conversionAccuracy = accurate ? "longterm" : "casual", this.invalid = config.invalid || null, this.matrix = matrix, this.isLuxonDuration = !0;
    }
    /**
     * Create Duration from a number of milliseconds.
     * @param {number} count of milliseconds
     * @param {Object} opts - options for parsing
     * @param {string} [opts.locale='en-US'] - the locale to use
     * @param {string} opts.numberingSystem - the numbering system to use
     * @param {string} [opts.conversionAccuracy='casual'] - the conversion system to use
     * @return {Duration}
     */
    static fromMillis(count, opts) {
      return _Duration.fromObject({ milliseconds: count }, opts);
    }
    /**
     * Create a Duration from a JavaScript object with keys like 'years' and 'hours'.
     * If this object is empty then a zero milliseconds duration is returned.
     * @param {Object} obj - the object to create the DateTime from
     * @param {number} obj.years
     * @param {number} obj.quarters
     * @param {number} obj.months
     * @param {number} obj.weeks
     * @param {number} obj.days
     * @param {number} obj.hours
     * @param {number} obj.minutes
     * @param {number} obj.seconds
     * @param {number} obj.milliseconds
     * @param {Object} [opts=[]] - options for creating this Duration
     * @param {string} [opts.locale='en-US'] - the locale to use
     * @param {string} opts.numberingSystem - the numbering system to use
     * @param {string} [opts.conversionAccuracy='casual'] - the preset conversion system to use
     * @param {string} [opts.matrix=Object] - the custom conversion system to use
     * @return {Duration}
     */
    static fromObject(obj, opts = {}) {
      if (obj == null || typeof obj != "object")
        throw new InvalidArgumentError(
          `Duration.fromObject: argument expected to be an object, got ${obj === null ? "null" : typeof obj}`
        );
      return new _Duration({
        values: normalizeObject(obj, _Duration.normalizeUnit),
        loc: Locale.fromObject(opts),
        conversionAccuracy: opts.conversionAccuracy,
        matrix: opts.matrix
      });
    }
    /**
     * Create a Duration from DurationLike.
     *
     * @param {Object | number | Duration} durationLike
     * One of:
     * - object with keys like 'years' and 'hours'.
     * - number representing milliseconds
     * - Duration instance
     * @return {Duration}
     */
    static fromDurationLike(durationLike) {
      if (isNumber(durationLike))
        return _Duration.fromMillis(durationLike);
      if (_Duration.isDuration(durationLike))
        return durationLike;
      if (typeof durationLike == "object")
        return _Duration.fromObject(durationLike);
      throw new InvalidArgumentError(
        `Unknown duration argument ${durationLike} of type ${typeof durationLike}`
      );
    }
    /**
     * Create a Duration from an ISO 8601 duration string.
     * @param {string} text - text to parse
     * @param {Object} opts - options for parsing
     * @param {string} [opts.locale='en-US'] - the locale to use
     * @param {string} opts.numberingSystem - the numbering system to use
     * @param {string} [opts.conversionAccuracy='casual'] - the preset conversion system to use
     * @param {string} [opts.matrix=Object] - the preset conversion system to use
     * @see https://en.wikipedia.org/wiki/ISO_8601#Durations
     * @example Duration.fromISO('P3Y6M1W4DT12H30M5S').toObject() //=> { years: 3, months: 6, weeks: 1, days: 4, hours: 12, minutes: 30, seconds: 5 }
     * @example Duration.fromISO('PT23H').toObject() //=> { hours: 23 }
     * @example Duration.fromISO('P5Y3M').toObject() //=> { years: 5, months: 3 }
     * @return {Duration}
     */
    static fromISO(text, opts) {
      let [parsed] = parseISODuration(text);
      return parsed ? _Duration.fromObject(parsed, opts) : _Duration.invalid("unparsable", `the input "${text}" can't be parsed as ISO 8601`);
    }
    /**
     * Create a Duration from an ISO 8601 time string.
     * @param {string} text - text to parse
     * @param {Object} opts - options for parsing
     * @param {string} [opts.locale='en-US'] - the locale to use
     * @param {string} opts.numberingSystem - the numbering system to use
     * @param {string} [opts.conversionAccuracy='casual'] - the preset conversion system to use
     * @param {string} [opts.matrix=Object] - the conversion system to use
     * @see https://en.wikipedia.org/wiki/ISO_8601#Times
     * @example Duration.fromISOTime('11:22:33.444').toObject() //=> { hours: 11, minutes: 22, seconds: 33, milliseconds: 444 }
     * @example Duration.fromISOTime('11:00').toObject() //=> { hours: 11, minutes: 0, seconds: 0 }
     * @example Duration.fromISOTime('T11:00').toObject() //=> { hours: 11, minutes: 0, seconds: 0 }
     * @example Duration.fromISOTime('1100').toObject() //=> { hours: 11, minutes: 0, seconds: 0 }
     * @example Duration.fromISOTime('T1100').toObject() //=> { hours: 11, minutes: 0, seconds: 0 }
     * @return {Duration}
     */
    static fromISOTime(text, opts) {
      let [parsed] = parseISOTimeOnly(text);
      return parsed ? _Duration.fromObject(parsed, opts) : _Duration.invalid("unparsable", `the input "${text}" can't be parsed as ISO 8601`);
    }
    /**
     * Create an invalid Duration.
     * @param {string} reason - simple string of why this datetime is invalid. Should not contain parameters or anything else data-dependent
     * @param {string} [explanation=null] - longer explanation, may include parameters and other useful debugging information
     * @return {Duration}
     */
    static invalid(reason, explanation = null) {
      if (!reason)
        throw new InvalidArgumentError("need to specify a reason the Duration is invalid");
      let invalid = reason instanceof Invalid ? reason : new Invalid(reason, explanation);
      if (Settings.throwOnInvalid)
        throw new InvalidDurationError(invalid);
      return new _Duration({ invalid });
    }
    /**
     * @private
     */
    static normalizeUnit(unit) {
      let normalized = {
        year: "years",
        years: "years",
        quarter: "quarters",
        quarters: "quarters",
        month: "months",
        months: "months",
        week: "weeks",
        weeks: "weeks",
        day: "days",
        days: "days",
        hour: "hours",
        hours: "hours",
        minute: "minutes",
        minutes: "minutes",
        second: "seconds",
        seconds: "seconds",
        millisecond: "milliseconds",
        milliseconds: "milliseconds"
      }[unit && unit.toLowerCase()];
      if (!normalized) throw new InvalidUnitError(unit);
      return normalized;
    }
    /**
     * Check if an object is a Duration. Works across context boundaries
     * @param {object} o
     * @return {boolean}
     */
    static isDuration(o) {
      return o && o.isLuxonDuration || !1;
    }
    /**
     * Get  the locale of a Duration, such 'en-GB'
     * @type {string}
     */
    get locale() {
      return this.isValid ? this.loc.locale : null;
    }
    /**
     * Get the numbering system of a Duration, such 'beng'. The numbering system is used when formatting the Duration
     *
     * @type {string}
     */
    get numberingSystem() {
      return this.isValid ? this.loc.numberingSystem : null;
    }
    /**
     * Returns a string representation of this Duration formatted according to the specified format string. You may use these tokens:
     * * `S` for milliseconds
     * * `s` for seconds
     * * `m` for minutes
     * * `h` for hours
     * * `d` for days
     * * `w` for weeks
     * * `M` for months
     * * `y` for years
     * Notes:
     * * Add padding by repeating the token, e.g. "yy" pads the years to two digits, "hhhh" pads the hours out to four digits
     * * Tokens can be escaped by wrapping with single quotes.
     * * The duration will be converted to the set of units in the format string using {@link Duration#shiftTo} and the Durations's conversion accuracy setting.
     * @param {string} fmt - the format string
     * @param {Object} opts - options
     * @param {boolean} [opts.floor=true] - floor numerical values
     * @param {'negative'|'all'|'negativeLargestOnly'} [opts.signMode=negative] - How to handle signs
     * @example Duration.fromObject({ years: 1, days: 6, seconds: 2 }).toFormat("y d s") //=> "1 6 2"
     * @example Duration.fromObject({ years: 1, days: 6, seconds: 2 }).toFormat("yy dd sss") //=> "01 06 002"
     * @example Duration.fromObject({ years: 1, days: 6, seconds: 2 }).toFormat("M S") //=> "12 518402000"
     * @example Duration.fromObject({ days: 6, seconds: 2 }).toFormat("d s", { signMode: "all" }) //=> "+6 +2"
     * @example Duration.fromObject({ days: -6, seconds: -2 }).toFormat("d s", { signMode: "all" }) //=> "-6 -2"
     * @example Duration.fromObject({ days: -6, seconds: -2 }).toFormat("d s", { signMode: "negativeLargestOnly" }) //=> "-6 2"
     * @return {string}
     */
    toFormat(fmt, opts = {}) {
      let fmtOpts = {
        ...opts,
        floor: opts.round !== !1 && opts.floor !== !1
      };
      return this.isValid ? Formatter.create(this.loc, fmtOpts).formatDurationFromString(this, fmt) : INVALID$2;
    }
    /**
     * Returns a string representation of a Duration with all units included.
     * To modify its behavior, use `listStyle` and any Intl.NumberFormat option, though `unitDisplay` is especially relevant.
     * @see https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/Intl/NumberFormat/NumberFormat#options
     * @param {Object} opts - Formatting options. Accepts the same keys as the options parameter of the native `Intl.NumberFormat` constructor, as well as `listStyle`.
     * @param {string} [opts.listStyle='narrow'] - How to format the merged list. Corresponds to the `style` property of the options parameter of the native `Intl.ListFormat` constructor.
     * @param {boolean} [opts.showZeros=true] - Show all units previously used by the duration even if they are zero
     * @example
     * ```js
     * var dur = Duration.fromObject({ months: 1, weeks: 0, hours: 5, minutes: 6 })
     * dur.toHuman() //=> '1 month, 0 weeks, 5 hours, 6 minutes'
     * dur.toHuman({ listStyle: "long" }) //=> '1 month, 0 weeks, 5 hours, and 6 minutes'
     * dur.toHuman({ unitDisplay: "short" }) //=> '1 mth, 0 wks, 5 hr, 6 min'
     * dur.toHuman({ showZeros: false }) //=> '1 month, 5 hours, 6 minutes'
     * ```
     */
    toHuman(opts = {}) {
      if (!this.isValid) return INVALID$2;
      let showZeros = opts.showZeros !== !1, l2 = orderedUnits$1.map((unit) => {
        let val = this.values[unit];
        return isUndefined(val) || val === 0 && !showZeros ? null : this.loc.numberFormatter({ style: "unit", unitDisplay: "long", ...opts, unit: unit.slice(0, -1) }).format(val);
      }).filter((n2) => n2);
      return this.loc.listFormatter({ type: "conjunction", style: opts.listStyle || "narrow", ...opts }).format(l2);
    }
    /**
     * Returns a JavaScript object with this Duration's values.
     * @example Duration.fromObject({ years: 1, days: 6, seconds: 2 }).toObject() //=> { years: 1, days: 6, seconds: 2 }
     * @return {Object}
     */
    toObject() {
      return this.isValid ? { ...this.values } : {};
    }
    /**
     * Returns an ISO 8601-compliant string representation of this Duration.
     * @see https://en.wikipedia.org/wiki/ISO_8601#Durations
     * @example Duration.fromObject({ years: 3, seconds: 45 }).toISO() //=> 'P3YT45S'
     * @example Duration.fromObject({ months: 4, seconds: 45 }).toISO() //=> 'P4MT45S'
     * @example Duration.fromObject({ months: 5 }).toISO() //=> 'P5M'
     * @example Duration.fromObject({ minutes: 5 }).toISO() //=> 'PT5M'
     * @example Duration.fromObject({ milliseconds: 6 }).toISO() //=> 'PT0.006S'
     * @return {string}
     */
    toISO() {
      if (!this.isValid) return null;
      let s2 = "P";
      return this.years !== 0 && (s2 += this.years + "Y"), (this.months !== 0 || this.quarters !== 0) && (s2 += this.months + this.quarters * 3 + "M"), this.weeks !== 0 && (s2 += this.weeks + "W"), this.days !== 0 && (s2 += this.days + "D"), (this.hours !== 0 || this.minutes !== 0 || this.seconds !== 0 || this.milliseconds !== 0) && (s2 += "T"), this.hours !== 0 && (s2 += this.hours + "H"), this.minutes !== 0 && (s2 += this.minutes + "M"), (this.seconds !== 0 || this.milliseconds !== 0) && (s2 += roundTo(this.seconds + this.milliseconds / 1e3, 3) + "S"), s2 === "P" && (s2 += "T0S"), s2;
    }
    /**
     * Returns an ISO 8601-compliant string representation of this Duration, formatted as a time of day.
     * Note that this will return null if the duration is invalid, negative, or equal to or greater than 24 hours.
     * @see https://en.wikipedia.org/wiki/ISO_8601#Times
     * @param {Object} opts - options
     * @param {boolean} [opts.suppressMilliseconds=false] - exclude milliseconds from the format if they're 0
     * @param {boolean} [opts.suppressSeconds=false] - exclude seconds from the format if they're 0
     * @param {boolean} [opts.includePrefix=false] - include the `T` prefix
     * @param {string} [opts.format='extended'] - choose between the basic and extended format
     * @example Duration.fromObject({ hours: 11 }).toISOTime() //=> '11:00:00.000'
     * @example Duration.fromObject({ hours: 11 }).toISOTime({ suppressMilliseconds: true }) //=> '11:00:00'
     * @example Duration.fromObject({ hours: 11 }).toISOTime({ suppressSeconds: true }) //=> '11:00'
     * @example Duration.fromObject({ hours: 11 }).toISOTime({ includePrefix: true }) //=> 'T11:00:00.000'
     * @example Duration.fromObject({ hours: 11 }).toISOTime({ format: 'basic' }) //=> '110000.000'
     * @return {string}
     */
    toISOTime(opts = {}) {
      if (!this.isValid) return null;
      let millis = this.toMillis();
      return millis < 0 || millis >= 864e5 ? null : (opts = {
        suppressMilliseconds: !1,
        suppressSeconds: !1,
        includePrefix: !1,
        format: "extended",
        ...opts,
        includeOffset: !1
      }, DateTime.fromMillis(millis, { zone: "UTC" }).toISOTime(opts));
    }
    /**
     * Returns an ISO 8601 representation of this Duration appropriate for use in JSON.
     * @return {string}
     */
    toJSON() {
      return this.toISO();
    }
    /**
     * Returns an ISO 8601 representation of this Duration appropriate for use in debugging.
     * @return {string}
     */
    toString() {
      return this.toISO();
    }
    /**
     * Returns a string representation of this Duration appropriate for the REPL.
     * @return {string}
     */
    [/* @__PURE__ */ Symbol.for("nodejs.util.inspect.custom")]() {
      return this.isValid ? `Duration { values: ${JSON.stringify(this.values)} }` : `Duration { Invalid, reason: ${this.invalidReason} }`;
    }
    /**
     * Returns an milliseconds value of this Duration.
     * @return {number}
     */
    toMillis() {
      return this.isValid ? durationToMillis(this.matrix, this.values) : NaN;
    }
    /**
     * Returns an milliseconds value of this Duration. Alias of {@link toMillis}
     * @return {number}
     */
    valueOf() {
      return this.toMillis();
    }
    /**
     * Make this Duration longer by the specified amount. Return a newly-constructed Duration.
     * @param {Duration|Object|number} duration - The amount to add. Either a Luxon Duration, a number of milliseconds, the object argument to Duration.fromObject()
     * @return {Duration}
     */
    plus(duration) {
      if (!this.isValid) return this;
      let dur = _Duration.fromDurationLike(duration), result = {};
      for (let k of orderedUnits$1)
        (hasOwnProperty(dur.values, k) || hasOwnProperty(this.values, k)) && (result[k] = dur.get(k) + this.get(k));
      return clone$1(this, { values: result }, !0);
    }
    /**
     * Make this Duration shorter by the specified amount. Return a newly-constructed Duration.
     * @param {Duration|Object|number} duration - The amount to subtract. Either a Luxon Duration, a number of milliseconds, the object argument to Duration.fromObject()
     * @return {Duration}
     */
    minus(duration) {
      if (!this.isValid) return this;
      let dur = _Duration.fromDurationLike(duration);
      return this.plus(dur.negate());
    }
    /**
     * Scale this Duration by the specified amount. Return a newly-constructed Duration.
     * @param {function} fn - The function to apply to each unit. Arity is 1 or 2: the value of the unit and, optionally, the unit name. Must return a number.
     * @example Duration.fromObject({ hours: 1, minutes: 30 }).mapUnits(x => x * 2) //=> { hours: 2, minutes: 60 }
     * @example Duration.fromObject({ hours: 1, minutes: 30 }).mapUnits((x, u) => u === "hours" ? x * 2 : x) //=> { hours: 2, minutes: 30 }
     * @return {Duration}
     */
    mapUnits(fn) {
      if (!this.isValid) return this;
      let result = {};
      for (let k of Object.keys(this.values))
        result[k] = asNumber(fn(this.values[k], k));
      return clone$1(this, { values: result }, !0);
    }
    /**
     * Get the value of unit.
     * @param {string} unit - a unit such as 'minute' or 'day'
     * @example Duration.fromObject({years: 2, days: 3}).get('years') //=> 2
     * @example Duration.fromObject({years: 2, days: 3}).get('months') //=> 0
     * @example Duration.fromObject({years: 2, days: 3}).get('days') //=> 3
     * @return {number}
     */
    get(unit) {
      return this[_Duration.normalizeUnit(unit)];
    }
    /**
     * "Set" the values of specified units. Return a newly-constructed Duration.
     * @param {Object} values - a mapping of units to numbers
     * @example dur.set({ years: 2017 })
     * @example dur.set({ hours: 8, minutes: 30 })
     * @return {Duration}
     */
    set(values) {
      if (!this.isValid) return this;
      let mixed = { ...this.values, ...normalizeObject(values, _Duration.normalizeUnit) };
      return clone$1(this, { values: mixed });
    }
    /**
     * "Set" the locale and/or numberingSystem.  Returns a newly-constructed Duration.
     * @example dur.reconfigure({ locale: 'en-GB' })
     * @return {Duration}
     */
    reconfigure({ locale, numberingSystem, conversionAccuracy, matrix } = {}) {
      let opts = { loc: this.loc.clone({ locale, numberingSystem }), matrix, conversionAccuracy };
      return clone$1(this, opts);
    }
    /**
     * Return the length of the duration in the specified unit.
     * @param {string} unit - a unit such as 'minutes' or 'days'
     * @example Duration.fromObject({years: 1}).as('days') //=> 365
     * @example Duration.fromObject({years: 1}).as('months') //=> 12
     * @example Duration.fromObject({hours: 60}).as('days') //=> 2.5
     * @return {number}
     */
    as(unit) {
      return this.isValid ? this.shiftTo(unit).get(unit) : NaN;
    }
    /**
     * Reduce this Duration to its canonical representation in its current units.
     * Assuming the overall value of the Duration is positive, this means:
     * - excessive values for lower-order units are converted to higher-order units (if possible, see first and second example)
     * - negative lower-order units are converted to higher order units (there must be such a higher order unit, otherwise
     *   the overall value would be negative, see third example)
     * - fractional values for higher-order units are converted to lower-order units (if possible, see fourth example)
     *
     * If the overall value is negative, the result of this method is equivalent to `this.negate().normalize().negate()`.
     * @example Duration.fromObject({ years: 2, days: 5000 }).normalize().toObject() //=> { years: 15, days: 255 }
     * @example Duration.fromObject({ days: 5000 }).normalize().toObject() //=> { days: 5000 }
     * @example Duration.fromObject({ hours: 12, minutes: -45 }).normalize().toObject() //=> { hours: 11, minutes: 15 }
     * @example Duration.fromObject({ years: 2.5, days: 0, hours: 0 }).normalize().toObject() //=> { years: 2, days: 182, hours: 12 }
     * @return {Duration}
     */
    normalize() {
      if (!this.isValid) return this;
      let vals = this.toObject();
      return normalizeValues(this.matrix, vals), clone$1(this, { values: vals }, !0);
    }
    /**
     * Rescale units to its largest representation
     * @example Duration.fromObject({ milliseconds: 90000 }).rescale().toObject() //=> { minutes: 1, seconds: 30 }
     * @return {Duration}
     */
    rescale() {
      if (!this.isValid) return this;
      let vals = removeZeroes(this.normalize().shiftToAll().toObject());
      return clone$1(this, { values: vals }, !0);
    }
    /**
     * Convert this Duration into its representation in a different set of units.
     * @example Duration.fromObject({ hours: 1, seconds: 30 }).shiftTo('minutes', 'milliseconds').toObject() //=> { minutes: 60, milliseconds: 30000 }
     * @return {Duration}
     */
    shiftTo(...units) {
      if (!this.isValid) return this;
      if (units.length === 0)
        return this;
      units = units.map((u) => _Duration.normalizeUnit(u));
      let built = {}, accumulated = {}, vals = this.toObject(), lastUnit;
      for (let k of orderedUnits$1)
        if (units.indexOf(k) >= 0) {
          lastUnit = k;
          let own = 0;
          for (let ak in accumulated)
            own += this.matrix[ak][k] * accumulated[ak], accumulated[ak] = 0;
          isNumber(vals[k]) && (own += vals[k]);
          let i = Math.trunc(own);
          built[k] = i, accumulated[k] = (own * 1e3 - i * 1e3) / 1e3;
        } else isNumber(vals[k]) && (accumulated[k] = vals[k]);
      for (let key in accumulated)
        accumulated[key] !== 0 && (built[lastUnit] += key === lastUnit ? accumulated[key] : accumulated[key] / this.matrix[lastUnit][key]);
      return normalizeValues(this.matrix, built), clone$1(this, { values: built }, !0);
    }
    /**
     * Shift this Duration to all available units.
     * Same as shiftTo("years", "months", "weeks", "days", "hours", "minutes", "seconds", "milliseconds")
     * @return {Duration}
     */
    shiftToAll() {
      return this.isValid ? this.shiftTo(
        "years",
        "months",
        "weeks",
        "days",
        "hours",
        "minutes",
        "seconds",
        "milliseconds"
      ) : this;
    }
    /**
     * Return the negative of this Duration.
     * @example Duration.fromObject({ hours: 1, seconds: 30 }).negate().toObject() //=> { hours: -1, seconds: -30 }
     * @return {Duration}
     */
    negate() {
      if (!this.isValid) return this;
      let negated = {};
      for (let k of Object.keys(this.values))
        negated[k] = this.values[k] === 0 ? 0 : -this.values[k];
      return clone$1(this, { values: negated }, !0);
    }
    /**
     * Removes all units with values equal to 0 from this Duration.
     * @example Duration.fromObject({ years: 2, days: 0, hours: 0, minutes: 0 }).removeZeros().toObject() //=> { years: 2 }
     * @return {Duration}
     */
    removeZeros() {
      if (!this.isValid) return this;
      let vals = removeZeroes(this.values);
      return clone$1(this, { values: vals }, !0);
    }
    /**
     * Get the years.
     * @type {number}
     */
    get years() {
      return this.isValid ? this.values.years || 0 : NaN;
    }
    /**
     * Get the quarters.
     * @type {number}
     */
    get quarters() {
      return this.isValid ? this.values.quarters || 0 : NaN;
    }
    /**
     * Get the months.
     * @type {number}
     */
    get months() {
      return this.isValid ? this.values.months || 0 : NaN;
    }
    /**
     * Get the weeks
     * @type {number}
     */
    get weeks() {
      return this.isValid ? this.values.weeks || 0 : NaN;
    }
    /**
     * Get the days.
     * @type {number}
     */
    get days() {
      return this.isValid ? this.values.days || 0 : NaN;
    }
    /**
     * Get the hours.
     * @type {number}
     */
    get hours() {
      return this.isValid ? this.values.hours || 0 : NaN;
    }
    /**
     * Get the minutes.
     * @type {number}
     */
    get minutes() {
      return this.isValid ? this.values.minutes || 0 : NaN;
    }
    /**
     * Get the seconds.
     * @return {number}
     */
    get seconds() {
      return this.isValid ? this.values.seconds || 0 : NaN;
    }
    /**
     * Get the milliseconds.
     * @return {number}
     */
    get milliseconds() {
      return this.isValid ? this.values.milliseconds || 0 : NaN;
    }
    /**
     * Returns whether the Duration is invalid. Invalid durations are returned by diff operations
     * on invalid DateTimes or Intervals.
     * @return {boolean}
     */
    get isValid() {
      return this.invalid === null;
    }
    /**
     * Returns an error code if this Duration became invalid, or null if the Duration is valid
     * @return {string}
     */
    get invalidReason() {
      return this.invalid ? this.invalid.reason : null;
    }
    /**
     * Returns an explanation of why this Duration became invalid, or null if the Duration is valid
     * @type {string}
     */
    get invalidExplanation() {
      return this.invalid ? this.invalid.explanation : null;
    }
    /**
     * Equality check
     * Two Durations are equal iff they have the same units and the same values for each unit.
     * @param {Duration} other
     * @return {boolean}
     */
    equals(other) {
      if (!this.isValid || !other.isValid || !this.loc.equals(other.loc))
        return !1;
      function eq(v1, v2) {
        return v1 === void 0 || v1 === 0 ? v2 === void 0 || v2 === 0 : v1 === v2;
      }
      for (let u of orderedUnits$1)
        if (!eq(this.values[u], other.values[u]))
          return !1;
      return !0;
    }
  }, INVALID$1 = "Invalid Interval";
  function validateStartEnd(start, end) {
    return !start || !start.isValid ? Interval.invalid("missing or invalid start") : !end || !end.isValid ? Interval.invalid("missing or invalid end") : end < start ? Interval.invalid(
      "end before start",
      `The end of an interval must be after its start, but you had start=${start.toISO()} and end=${end.toISO()}`
    ) : null;
  }
  var Interval = class _Interval {
    /**
     * @private
     */
    constructor(config) {
      this.s = config.start, this.e = config.end, this.invalid = config.invalid || null, this.isLuxonInterval = !0;
    }
    /**
     * Create an invalid Interval.
     * @param {string} reason - simple string of why this Interval is invalid. Should not contain parameters or anything else data-dependent
     * @param {string} [explanation=null] - longer explanation, may include parameters and other useful debugging information
     * @return {Interval}
     */
    static invalid(reason, explanation = null) {
      if (!reason)
        throw new InvalidArgumentError("need to specify a reason the Interval is invalid");
      let invalid = reason instanceof Invalid ? reason : new Invalid(reason, explanation);
      if (Settings.throwOnInvalid)
        throw new InvalidIntervalError(invalid);
      return new _Interval({ invalid });
    }
    /**
     * Create an Interval from a start DateTime and an end DateTime. Inclusive of the start but not the end.
     * @param {DateTime|Date|Object} start
     * @param {DateTime|Date|Object} end
     * @return {Interval}
     */
    static fromDateTimes(start, end) {
      let builtStart = friendlyDateTime(start), builtEnd = friendlyDateTime(end), validateError = validateStartEnd(builtStart, builtEnd);
      return validateError ?? new _Interval({
        start: builtStart,
        end: builtEnd
      });
    }
    /**
     * Create an Interval from a start DateTime and a Duration to extend to.
     * @param {DateTime|Date|Object} start
     * @param {Duration|Object|number} duration - the length of the Interval.
     * @return {Interval}
     */
    static after(start, duration) {
      let dur = Duration.fromDurationLike(duration), dt = friendlyDateTime(start);
      return _Interval.fromDateTimes(dt, dt.plus(dur));
    }
    /**
     * Create an Interval from an end DateTime and a Duration to extend backwards to.
     * @param {DateTime|Date|Object} end
     * @param {Duration|Object|number} duration - the length of the Interval.
     * @return {Interval}
     */
    static before(end, duration) {
      let dur = Duration.fromDurationLike(duration), dt = friendlyDateTime(end);
      return _Interval.fromDateTimes(dt.minus(dur), dt);
    }
    /**
     * Create an Interval from an ISO 8601 string.
     * Accepts `<start>/<end>`, `<start>/<duration>`, and `<duration>/<end>` formats.
     * @param {string} text - the ISO string to parse
     * @param {Object} [opts] - options to pass {@link DateTime#fromISO} and optionally {@link Duration#fromISO}
     * @see https://en.wikipedia.org/wiki/ISO_8601#Time_intervals
     * @return {Interval}
     */
    static fromISO(text, opts) {
      let [s2, e] = (text || "").split("/", 2);
      if (s2 && e) {
        let start, startIsValid;
        try {
          start = DateTime.fromISO(s2, opts), startIsValid = start.isValid;
        } catch {
          startIsValid = !1;
        }
        let end, endIsValid;
        try {
          end = DateTime.fromISO(e, opts), endIsValid = end.isValid;
        } catch {
          endIsValid = !1;
        }
        if (startIsValid && endIsValid)
          return _Interval.fromDateTimes(start, end);
        if (startIsValid) {
          let dur = Duration.fromISO(e, opts);
          if (dur.isValid)
            return _Interval.after(start, dur);
        } else if (endIsValid) {
          let dur = Duration.fromISO(s2, opts);
          if (dur.isValid)
            return _Interval.before(end, dur);
        }
      }
      return _Interval.invalid("unparsable", `the input "${text}" can't be parsed as ISO 8601`);
    }
    /**
     * Check if an object is an Interval. Works across context boundaries
     * @param {object} o
     * @return {boolean}
     */
    static isInterval(o) {
      return o && o.isLuxonInterval || !1;
    }
    /**
     * Returns the start of the Interval
     * @type {DateTime}
     */
    get start() {
      return this.isValid ? this.s : null;
    }
    /**
     * Returns the end of the Interval. This is the first instant which is not part of the interval
     * (Interval is half-open).
     * @type {DateTime}
     */
    get end() {
      return this.isValid ? this.e : null;
    }
    /**
     * Returns the last DateTime included in the interval (since end is not part of the interval)
     * @type {DateTime}
     */
    get lastDateTime() {
      return this.isValid && this.e ? this.e.minus(1) : null;
    }
    /**
     * Returns whether this Interval's end is at least its start, meaning that the Interval isn't 'backwards'.
     * @type {boolean}
     */
    get isValid() {
      return this.invalidReason === null;
    }
    /**
     * Returns an error code if this Interval is invalid, or null if the Interval is valid
     * @type {string}
     */
    get invalidReason() {
      return this.invalid ? this.invalid.reason : null;
    }
    /**
     * Returns an explanation of why this Interval became invalid, or null if the Interval is valid
     * @type {string}
     */
    get invalidExplanation() {
      return this.invalid ? this.invalid.explanation : null;
    }
    /**
     * Returns the length of the Interval in the specified unit.
     * @param {string} unit - the unit (such as 'hours' or 'days') to return the length in.
     * @return {number}
     */
    length(unit = "milliseconds") {
      return this.isValid ? this.toDuration(unit).get(unit) : NaN;
    }
    /**
     * Returns the count of minutes, hours, days, months, or years included in the Interval, even in part.
     * Unlike {@link Interval#length} this counts sections of the calendar, not periods of time, e.g. specifying 'day'
     * asks 'what dates are included in this interval?', not 'how many days long is this interval?'
     * @param {string} [unit='milliseconds'] - the unit of time to count.
     * @param {Object} opts - options
     * @param {boolean} [opts.useLocaleWeeks=false] - If true, use weeks based on the locale, i.e. use the locale-dependent start of the week; this operation will always use the locale of the start DateTime
     * @return {number}
     */
    count(unit = "milliseconds", opts) {
      if (!this.isValid) return NaN;
      let start = this.start.startOf(unit, opts), end;
      return opts?.useLocaleWeeks ? end = this.end.reconfigure({ locale: start.locale }) : end = this.end, end = end.startOf(unit, opts), Math.floor(end.diff(start, unit).get(unit)) + (end.valueOf() !== this.end.valueOf());
    }
    /**
     * Returns whether this Interval's start and end are both in the same unit of time
     * @param {string} unit - the unit of time to check sameness on
     * @return {boolean}
     */
    hasSame(unit) {
      return this.isValid ? this.isEmpty() || this.e.minus(1).hasSame(this.s, unit) : !1;
    }
    /**
     * Return whether this Interval has the same start and end DateTimes.
     * @return {boolean}
     */
    isEmpty() {
      return this.s.valueOf() === this.e.valueOf();
    }
    /**
     * Return whether this Interval's start is after the specified DateTime.
     * @param {DateTime} dateTime
     * @return {boolean}
     */
    isAfter(dateTime) {
      return this.isValid ? this.s > dateTime : !1;
    }
    /**
     * Return whether this Interval's end is before the specified DateTime.
     * @param {DateTime} dateTime
     * @return {boolean}
     */
    isBefore(dateTime) {
      return this.isValid ? this.e <= dateTime : !1;
    }
    /**
     * Return whether this Interval contains the specified DateTime.
     * @param {DateTime} dateTime
     * @return {boolean}
     */
    contains(dateTime) {
      return this.isValid ? this.s <= dateTime && this.e > dateTime : !1;
    }
    /**
     * "Sets" the start and/or end dates. Returns a newly-constructed Interval.
     * @param {Object} values - the values to set
     * @param {DateTime} values.start - the starting DateTime
     * @param {DateTime} values.end - the ending DateTime
     * @return {Interval}
     */
    set({ start, end } = {}) {
      return this.isValid ? _Interval.fromDateTimes(start || this.s, end || this.e) : this;
    }
    /**
     * Split this Interval at each of the specified DateTimes
     * @param {...DateTime} dateTimes - the unit of time to count.
     * @return {Array}
     */
    splitAt(...dateTimes) {
      if (!this.isValid) return [];
      let sorted = dateTimes.map(friendlyDateTime).filter((d) => this.contains(d)).sort((a, b) => a.toMillis() - b.toMillis()), results = [], { s: s2 } = this, i = 0;
      for (; s2 < this.e; ) {
        let added = sorted[i] || this.e, next = +added > +this.e ? this.e : added;
        results.push(_Interval.fromDateTimes(s2, next)), s2 = next, i += 1;
      }
      return results;
    }
    /**
     * Split this Interval into smaller Intervals, each of the specified length.
     * Left over time is grouped into a smaller interval
     * @param {Duration|Object|number} duration - The length of each resulting interval.
     * @return {Array}
     */
    splitBy(duration) {
      let dur = Duration.fromDurationLike(duration);
      if (!this.isValid || !dur.isValid || dur.as("milliseconds") === 0)
        return [];
      let { s: s2 } = this, idx = 1, next, results = [];
      for (; s2 < this.e; ) {
        let added = this.start.plus(dur.mapUnits((x) => x * idx));
        next = +added > +this.e ? this.e : added, results.push(_Interval.fromDateTimes(s2, next)), s2 = next, idx += 1;
      }
      return results;
    }
    /**
     * Split this Interval into the specified number of smaller intervals.
     * @param {number} numberOfParts - The number of Intervals to divide the Interval into.
     * @return {Array}
     */
    divideEqually(numberOfParts) {
      return this.isValid ? this.splitBy(this.length() / numberOfParts).slice(0, numberOfParts) : [];
    }
    /**
     * Return whether this Interval overlaps with the specified Interval
     * @param {Interval} other
     * @return {boolean}
     */
    overlaps(other) {
      return this.e > other.s && this.s < other.e;
    }
    /**
     * Return whether this Interval's end is adjacent to the specified Interval's start.
     * @param {Interval} other
     * @return {boolean}
     */
    abutsStart(other) {
      return this.isValid ? +this.e == +other.s : !1;
    }
    /**
     * Return whether this Interval's start is adjacent to the specified Interval's end.
     * @param {Interval} other
     * @return {boolean}
     */
    abutsEnd(other) {
      return this.isValid ? +other.e == +this.s : !1;
    }
    /**
     * Returns true if this Interval fully contains the specified Interval, specifically if the intersect (of this Interval and the other Interval) is equal to the other Interval; false otherwise.
     * @param {Interval} other
     * @return {boolean}
     */
    engulfs(other) {
      return this.isValid ? this.s <= other.s && this.e >= other.e : !1;
    }
    /**
     * Return whether this Interval has the same start and end as the specified Interval.
     * @param {Interval} other
     * @return {boolean}
     */
    equals(other) {
      return !this.isValid || !other.isValid ? !1 : this.s.equals(other.s) && this.e.equals(other.e);
    }
    /**
     * Return an Interval representing the intersection of this Interval and the specified Interval.
     * Specifically, the resulting Interval has the maximum start time and the minimum end time of the two Intervals.
     * Returns null if the intersection is empty, meaning, the intervals don't intersect.
     * @param {Interval} other
     * @return {Interval}
     */
    intersection(other) {
      if (!this.isValid) return this;
      let s2 = this.s > other.s ? this.s : other.s, e = this.e < other.e ? this.e : other.e;
      return s2 >= e ? null : _Interval.fromDateTimes(s2, e);
    }
    /**
     * Return an Interval representing the union of this Interval and the specified Interval.
     * Specifically, the resulting Interval has the minimum start time and the maximum end time of the two Intervals.
     * @param {Interval} other
     * @return {Interval}
     */
    union(other) {
      if (!this.isValid) return this;
      let s2 = this.s < other.s ? this.s : other.s, e = this.e > other.e ? this.e : other.e;
      return _Interval.fromDateTimes(s2, e);
    }
    /**
     * Merge an array of Intervals into an equivalent minimal set of Intervals.
     * Combines overlapping and adjacent Intervals.
     * The resulting array will contain the Intervals in ascending order, that is, starting with the earliest Interval
     * and ending with the latest.
     *
     * @param {Array} intervals
     * @return {Array}
     */
    static merge(intervals) {
      let [found, final] = intervals.sort((a, b) => a.s - b.s).reduce(
        ([sofar, current], item) => current ? current.overlaps(item) || current.abutsStart(item) ? [sofar, current.union(item)] : [sofar.concat([current]), item] : [sofar, item],
        [[], null]
      );
      return final && found.push(final), found;
    }
    /**
     * Return an array of Intervals representing the spans of time that only appear in one of the specified Intervals.
     * @param {Array} intervals
     * @return {Array}
     */
    static xor(intervals) {
      let start = null, currentCount = 0, results = [], ends = intervals.map((i) => [
        { time: i.s, type: "s" },
        { time: i.e, type: "e" }
      ]), flattened = Array.prototype.concat(...ends), arr = flattened.sort((a, b) => a.time - b.time);
      for (let i of arr)
        currentCount += i.type === "s" ? 1 : -1, currentCount === 1 ? start = i.time : (start && +start != +i.time && results.push(_Interval.fromDateTimes(start, i.time)), start = null);
      return _Interval.merge(results);
    }
    /**
     * Return an Interval representing the span of time in this Interval that doesn't overlap with any of the specified Intervals.
     * @param {...Interval} intervals
     * @return {Array}
     */
    difference(...intervals) {
      return _Interval.xor([this].concat(intervals)).map((i) => this.intersection(i)).filter((i) => i && !i.isEmpty());
    }
    /**
     * Returns a string representation of this Interval appropriate for debugging.
     * @return {string}
     */
    toString() {
      return this.isValid ? `[${this.s.toISO()} – ${this.e.toISO()})` : INVALID$1;
    }
    /**
     * Returns a string representation of this Interval appropriate for the REPL.
     * @return {string}
     */
    [/* @__PURE__ */ Symbol.for("nodejs.util.inspect.custom")]() {
      return this.isValid ? `Interval { start: ${this.s.toISO()}, end: ${this.e.toISO()} }` : `Interval { Invalid, reason: ${this.invalidReason} }`;
    }
    /**
     * Returns a localized string representing this Interval. Accepts the same options as the
     * Intl.DateTimeFormat constructor and any presets defined by Luxon, such as
     * {@link DateTime.DATE_FULL} or {@link DateTime.TIME_SIMPLE}. The exact behavior of this method
     * is browser-specific, but in general it will return an appropriate representation of the
     * Interval in the assigned locale. Defaults to the system's locale if no locale has been
     * specified.
     * @see https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/DateTimeFormat
     * @param {Object} [formatOpts=DateTime.DATE_SHORT] - Either a DateTime preset or
     * Intl.DateTimeFormat constructor options.
     * @param {Object} opts - Options to override the configuration of the start DateTime.
     * @example Interval.fromISO('2022-11-07T09:00Z/2022-11-08T09:00Z').toLocaleString(); //=> 11/7/2022 – 11/8/2022
     * @example Interval.fromISO('2022-11-07T09:00Z/2022-11-08T09:00Z').toLocaleString(DateTime.DATE_FULL); //=> November 7 – 8, 2022
     * @example Interval.fromISO('2022-11-07T09:00Z/2022-11-08T09:00Z').toLocaleString(DateTime.DATE_FULL, { locale: 'fr-FR' }); //=> 7–8 novembre 2022
     * @example Interval.fromISO('2022-11-07T17:00Z/2022-11-07T19:00Z').toLocaleString(DateTime.TIME_SIMPLE); //=> 6:00 – 8:00 PM
     * @example Interval.fromISO('2022-11-07T17:00Z/2022-11-07T19:00Z').toLocaleString({ weekday: 'short', month: 'short', day: '2-digit', hour: '2-digit', minute: '2-digit' }); //=> Mon, Nov 07, 6:00 – 8:00 p
     * @return {string}
     */
    toLocaleString(formatOpts = DATE_SHORT, opts = {}) {
      return this.isValid ? Formatter.create(this.s.loc.clone(opts), formatOpts).formatInterval(this) : INVALID$1;
    }
    /**
     * Returns an ISO 8601-compliant string representation of this Interval.
     * @see https://en.wikipedia.org/wiki/ISO_8601#Time_intervals
     * @param {Object} opts - The same options as {@link DateTime#toISO}
     * @return {string}
     */
    toISO(opts) {
      return this.isValid ? `${this.s.toISO(opts)}/${this.e.toISO(opts)}` : INVALID$1;
    }
    /**
     * Returns an ISO 8601-compliant string representation of date of this Interval.
     * The time components are ignored.
     * @see https://en.wikipedia.org/wiki/ISO_8601#Time_intervals
     * @return {string}
     */
    toISODate() {
      return this.isValid ? `${this.s.toISODate()}/${this.e.toISODate()}` : INVALID$1;
    }
    /**
     * Returns an ISO 8601-compliant string representation of time of this Interval.
     * The date components are ignored.
     * @see https://en.wikipedia.org/wiki/ISO_8601#Time_intervals
     * @param {Object} opts - The same options as {@link DateTime#toISO}
     * @return {string}
     */
    toISOTime(opts) {
      return this.isValid ? `${this.s.toISOTime(opts)}/${this.e.toISOTime(opts)}` : INVALID$1;
    }
    /**
     * Returns a string representation of this Interval formatted according to the specified format
     * string. **You may not want this.** See {@link Interval#toLocaleString} for a more flexible
     * formatting tool.
     * @param {string} dateFormat - The format string. This string formats the start and end time.
     * See {@link DateTime#toFormat} for details.
     * @param {Object} opts - Options.
     * @param {string} [opts.separator =  ' – '] - A separator to place between the start and end
     * representations.
     * @return {string}
     */
    toFormat(dateFormat, { separator = " – " } = {}) {
      return this.isValid ? `${this.s.toFormat(dateFormat)}${separator}${this.e.toFormat(dateFormat)}` : INVALID$1;
    }
    /**
     * Return a Duration representing the time spanned by this interval.
     * @param {string|string[]} [unit=['milliseconds']] - the unit or units (such as 'hours' or 'days') to include in the duration.
     * @param {Object} opts - options that affect the creation of the Duration
     * @param {string} [opts.conversionAccuracy='casual'] - the conversion system to use
     * @example Interval.fromDateTimes(dt1, dt2).toDuration().toObject() //=> { milliseconds: 88489257 }
     * @example Interval.fromDateTimes(dt1, dt2).toDuration('days').toObject() //=> { days: 1.0241812152777778 }
     * @example Interval.fromDateTimes(dt1, dt2).toDuration(['hours', 'minutes']).toObject() //=> { hours: 24, minutes: 34.82095 }
     * @example Interval.fromDateTimes(dt1, dt2).toDuration(['hours', 'minutes', 'seconds']).toObject() //=> { hours: 24, minutes: 34, seconds: 49.257 }
     * @example Interval.fromDateTimes(dt1, dt2).toDuration('seconds').toObject() //=> { seconds: 88489.257 }
     * @return {Duration}
     */
    toDuration(unit, opts) {
      return this.isValid ? this.e.diff(this.s, unit, opts) : Duration.invalid(this.invalidReason);
    }
    /**
     * Run mapFn on the interval start and end, returning a new Interval from the resulting DateTimes
     * @param {function} mapFn
     * @return {Interval}
     * @example Interval.fromDateTimes(dt1, dt2).mapEndpoints(endpoint => endpoint.toUTC())
     * @example Interval.fromDateTimes(dt1, dt2).mapEndpoints(endpoint => endpoint.plus({ hours: 2 }))
     */
    mapEndpoints(mapFn) {
      return _Interval.fromDateTimes(mapFn(this.s), mapFn(this.e));
    }
  }, Info = class {
    /**
     * Return whether the specified zone contains a DST.
     * @param {string|Zone} [zone='local'] - Zone to check. Defaults to the environment's local zone.
     * @return {boolean}
     */
    static hasDST(zone = Settings.defaultZone) {
      let proto = DateTime.now().setZone(zone).set({ month: 12 });
      return !zone.isUniversal && proto.offset !== proto.set({ month: 6 }).offset;
    }
    /**
     * Return whether the specified zone is a valid IANA specifier.
     * @param {string} zone - Zone to check
     * @return {boolean}
     */
    static isValidIANAZone(zone) {
      return IANAZone.isValidZone(zone);
    }
    /**
     * Converts the input into a {@link Zone} instance.
     *
     * * If `input` is already a Zone instance, it is returned unchanged.
     * * If `input` is a string containing a valid time zone name, a Zone instance
     *   with that name is returned.
     * * If `input` is a string that doesn't refer to a known time zone, a Zone
     *   instance with {@link Zone#isValid} == false is returned.
     * * If `input is a number, a Zone instance with the specified fixed offset
     *   in minutes is returned.
     * * If `input` is `null` or `undefined`, the default zone is returned.
     * @param {string|Zone|number} [input] - the value to be converted
     * @return {Zone}
     */
    static normalizeZone(input) {
      return normalizeZone(input, Settings.defaultZone);
    }
    /**
     * Get the weekday on which the week starts according to the given locale.
     * @param {Object} opts - options
     * @param {string} [opts.locale] - the locale code
     * @param {string} [opts.locObj=null] - an existing locale object to use
     * @returns {number} the start of the week, 1 for Monday through 7 for Sunday
     */
    static getStartOfWeek({ locale = null, locObj = null } = {}) {
      return (locObj || Locale.create(locale)).getStartOfWeek();
    }
    /**
     * Get the minimum number of days necessary in a week before it is considered part of the next year according
     * to the given locale.
     * @param {Object} opts - options
     * @param {string} [opts.locale] - the locale code
     * @param {string} [opts.locObj=null] - an existing locale object to use
     * @returns {number}
     */
    static getMinimumDaysInFirstWeek({ locale = null, locObj = null } = {}) {
      return (locObj || Locale.create(locale)).getMinDaysInFirstWeek();
    }
    /**
     * Get the weekdays, which are considered the weekend according to the given locale
     * @param {Object} opts - options
     * @param {string} [opts.locale] - the locale code
     * @param {string} [opts.locObj=null] - an existing locale object to use
     * @returns {number[]} an array of weekdays, 1 for Monday through 7 for Sunday
     */
    static getWeekendWeekdays({ locale = null, locObj = null } = {}) {
      return (locObj || Locale.create(locale)).getWeekendDays().slice();
    }
    /**
     * Return an array of standalone month names.
     * @see https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/DateTimeFormat
     * @param {string} [length='long'] - the length of the month representation, such as "numeric", "2-digit", "narrow", "short", "long"
     * @param {Object} opts - options
     * @param {string} [opts.locale] - the locale code
     * @param {string} [opts.numberingSystem=null] - the numbering system
     * @param {string} [opts.locObj=null] - an existing locale object to use
     * @param {string} [opts.outputCalendar='gregory'] - the calendar
     * @example Info.months()[0] //=> 'January'
     * @example Info.months('short')[0] //=> 'Jan'
     * @example Info.months('numeric')[0] //=> '1'
     * @example Info.months('short', { locale: 'fr-CA' } )[0] //=> 'janv.'
     * @example Info.months('numeric', { locale: 'ar' })[0] //=> '١'
     * @example Info.months('long', { outputCalendar: 'islamic' })[0] //=> 'Rabiʻ I'
     * @return {Array}
     */
    static months(length = "long", { locale = null, numberingSystem = null, locObj = null, outputCalendar = "gregory" } = {}) {
      return (locObj || Locale.create(locale, numberingSystem, outputCalendar)).months(length);
    }
    /**
     * Return an array of format month names.
     * Format months differ from standalone months in that they're meant to appear next to the day of the month. In some languages, that
     * changes the string.
     * See {@link Info#months}
     * @param {string} [length='long'] - the length of the month representation, such as "numeric", "2-digit", "narrow", "short", "long"
     * @param {Object} opts - options
     * @param {string} [opts.locale] - the locale code
     * @param {string} [opts.numberingSystem=null] - the numbering system
     * @param {string} [opts.locObj=null] - an existing locale object to use
     * @param {string} [opts.outputCalendar='gregory'] - the calendar
     * @return {Array}
     */
    static monthsFormat(length = "long", { locale = null, numberingSystem = null, locObj = null, outputCalendar = "gregory" } = {}) {
      return (locObj || Locale.create(locale, numberingSystem, outputCalendar)).months(length, !0);
    }
    /**
     * Return an array of standalone week names.
     * @see https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/DateTimeFormat
     * @param {string} [length='long'] - the length of the weekday representation, such as "narrow", "short", "long".
     * @param {Object} opts - options
     * @param {string} [opts.locale] - the locale code
     * @param {string} [opts.numberingSystem=null] - the numbering system
     * @param {string} [opts.locObj=null] - an existing locale object to use
     * @example Info.weekdays()[0] //=> 'Monday'
     * @example Info.weekdays('short')[0] //=> 'Mon'
     * @example Info.weekdays('short', { locale: 'fr-CA' })[0] //=> 'lun.'
     * @example Info.weekdays('short', { locale: 'ar' })[0] //=> 'الاثنين'
     * @return {Array}
     */
    static weekdays(length = "long", { locale = null, numberingSystem = null, locObj = null } = {}) {
      return (locObj || Locale.create(locale, numberingSystem, null)).weekdays(length);
    }
    /**
     * Return an array of format week names.
     * Format weekdays differ from standalone weekdays in that they're meant to appear next to more date information. In some languages, that
     * changes the string.
     * See {@link Info#weekdays}
     * @param {string} [length='long'] - the length of the month representation, such as "narrow", "short", "long".
     * @param {Object} opts - options
     * @param {string} [opts.locale=null] - the locale code
     * @param {string} [opts.numberingSystem=null] - the numbering system
     * @param {string} [opts.locObj=null] - an existing locale object to use
     * @return {Array}
     */
    static weekdaysFormat(length = "long", { locale = null, numberingSystem = null, locObj = null } = {}) {
      return (locObj || Locale.create(locale, numberingSystem, null)).weekdays(length, !0);
    }
    /**
     * Return an array of meridiems.
     * @param {Object} opts - options
     * @param {string} [opts.locale] - the locale code
     * @example Info.meridiems() //=> [ 'AM', 'PM' ]
     * @example Info.meridiems({ locale: 'my' }) //=> [ 'နံနက်', 'ညနေ' ]
     * @return {Array}
     */
    static meridiems({ locale = null } = {}) {
      return Locale.create(locale).meridiems();
    }
    /**
     * Return an array of eras, such as ['BC', 'AD']. The locale can be specified, but the calendar system is always Gregorian.
     * @param {string} [length='short'] - the length of the era representation, such as "short" or "long".
     * @param {Object} opts - options
     * @param {string} [opts.locale] - the locale code
     * @example Info.eras() //=> [ 'BC', 'AD' ]
     * @example Info.eras('long') //=> [ 'Before Christ', 'Anno Domini' ]
     * @example Info.eras('long', { locale: 'fr' }) //=> [ 'avant Jésus-Christ', 'après Jésus-Christ' ]
     * @return {Array}
     */
    static eras(length = "short", { locale = null } = {}) {
      return Locale.create(locale, null, "gregory").eras(length);
    }
    /**
     * Return the set of available features in this environment.
     * Some features of Luxon are not available in all environments. For example, on older browsers, relative time formatting support is not available. Use this function to figure out if that's the case.
     * Keys:
     * * `relative`: whether this environment supports relative time formatting
     * * `localeWeek`: whether this environment supports different weekdays for the start of the week based on the locale
     * @example Info.features() //=> { relative: false, localeWeek: true }
     * @return {Object}
     */
    static features() {
      return { relative: hasRelative(), localeWeek: hasLocaleWeekInfo() };
    }
  };
  function dayDiff(earlier, later) {
    let utcDayStart = (dt) => dt.toUTC(0, { keepLocalTime: !0 }).startOf("day").valueOf(), ms = utcDayStart(later) - utcDayStart(earlier);
    return Math.floor(Duration.fromMillis(ms).as("days"));
  }
  function highOrderDiffs(cursor, later, units) {
    let differs = [
      ["years", (a, b) => b.year - a.year],
      ["quarters", (a, b) => b.quarter - a.quarter + (b.year - a.year) * 4],
      ["months", (a, b) => b.month - a.month + (b.year - a.year) * 12],
      [
        "weeks",
        (a, b) => {
          let days = dayDiff(a, b);
          return (days - days % 7) / 7;
        }
      ],
      ["days", dayDiff]
    ], results = {}, earlier = cursor, lowestOrder, highWater;
    for (let [unit, differ] of differs)
      units.indexOf(unit) >= 0 && (lowestOrder = unit, results[unit] = differ(cursor, later), highWater = earlier.plus(results), highWater > later ? (results[unit]--, cursor = earlier.plus(results), cursor > later && (highWater = cursor, results[unit]--, cursor = earlier.plus(results))) : cursor = highWater);
    return [cursor, results, highWater, lowestOrder];
  }
  function diff(earlier, later, units, opts) {
    let [cursor, results, highWater, lowestOrder] = highOrderDiffs(earlier, later, units), remainingMillis = later - cursor, lowerOrderUnits = units.filter(
      (u) => ["hours", "minutes", "seconds", "milliseconds"].indexOf(u) >= 0
    );
    lowerOrderUnits.length === 0 && (highWater < later && (highWater = cursor.plus({ [lowestOrder]: 1 })), highWater !== cursor && (results[lowestOrder] = (results[lowestOrder] || 0) + remainingMillis / (highWater - cursor)));
    let duration = Duration.fromObject(results, opts);
    return lowerOrderUnits.length > 0 ? Duration.fromMillis(remainingMillis, opts).shiftTo(...lowerOrderUnits).plus(duration) : duration;
  }
  var MISSING_FTP = "missing Intl.DateTimeFormat.formatToParts support";
  function intUnit(regex, post = (i) => i) {
    return { regex, deser: ([s2]) => post(parseDigits(s2)) };
  }
  var NBSP = " ", spaceOrNBSP = `[ ${NBSP}]`, spaceOrNBSPRegExp = new RegExp(spaceOrNBSP, "g");
  function fixListRegex(s2) {
    return s2.replace(/\./g, "\\.?").replace(spaceOrNBSPRegExp, spaceOrNBSP);
  }
  function stripInsensitivities(s2) {
    return s2.replace(/\./g, "").replace(spaceOrNBSPRegExp, " ").toLowerCase();
  }
  function oneOf(strings, startIndex) {
    return strings === null ? null : {
      regex: RegExp(strings.map(fixListRegex).join("|")),
      deser: ([s2]) => strings.findIndex((i) => stripInsensitivities(s2) === stripInsensitivities(i)) + startIndex
    };
  }
  function offset(regex, groups) {
    return { regex, deser: ([, h, m]) => signedOffset(h, m), groups };
  }
  function simple(regex) {
    return { regex, deser: ([s2]) => s2 };
  }
  function escapeToken(value) {
    return value.replace(/[\-\[\]{}()*+?.,\\\^$|#\s]/g, "\\$&");
  }
  function unitForToken(token, loc) {
    let one = digitRegex(loc), two = digitRegex(loc, "{2}"), three = digitRegex(loc, "{3}"), four = digitRegex(loc, "{4}"), six = digitRegex(loc, "{6}"), oneOrTwo = digitRegex(loc, "{1,2}"), oneToThree = digitRegex(loc, "{1,3}"), oneToSix = digitRegex(loc, "{1,6}"), oneToNine = digitRegex(loc, "{1,9}"), twoToFour = digitRegex(loc, "{2,4}"), fourToSix = digitRegex(loc, "{4,6}"), literal = (t2) => ({ regex: RegExp(escapeToken(t2.val)), deser: ([s2]) => s2, literal: !0 }), unit = ((t2) => {
      if (token.literal)
        return literal(t2);
      switch (t2.val) {
        // era
        case "G":
          return oneOf(loc.eras("short"), 0);
        case "GG":
          return oneOf(loc.eras("long"), 0);
        // years
        case "y":
          return intUnit(oneToSix);
        case "yy":
          return intUnit(twoToFour, untruncateYear);
        case "yyyy":
          return intUnit(four);
        case "yyyyy":
          return intUnit(fourToSix);
        case "yyyyyy":
          return intUnit(six);
        // months
        case "M":
          return intUnit(oneOrTwo);
        case "MM":
          return intUnit(two);
        case "MMM":
          return oneOf(loc.months("short", !0), 1);
        case "MMMM":
          return oneOf(loc.months("long", !0), 1);
        case "L":
          return intUnit(oneOrTwo);
        case "LL":
          return intUnit(two);
        case "LLL":
          return oneOf(loc.months("short", !1), 1);
        case "LLLL":
          return oneOf(loc.months("long", !1), 1);
        // dates
        case "d":
          return intUnit(oneOrTwo);
        case "dd":
          return intUnit(two);
        // ordinals
        case "o":
          return intUnit(oneToThree);
        case "ooo":
          return intUnit(three);
        // time
        case "HH":
          return intUnit(two);
        case "H":
          return intUnit(oneOrTwo);
        case "hh":
          return intUnit(two);
        case "h":
          return intUnit(oneOrTwo);
        case "mm":
          return intUnit(two);
        case "m":
          return intUnit(oneOrTwo);
        case "q":
          return intUnit(oneOrTwo);
        case "qq":
          return intUnit(two);
        case "s":
          return intUnit(oneOrTwo);
        case "ss":
          return intUnit(two);
        case "S":
          return intUnit(oneToThree);
        case "SSS":
          return intUnit(three);
        case "u":
          return simple(oneToNine);
        case "uu":
          return simple(oneOrTwo);
        case "uuu":
          return intUnit(one);
        // meridiem
        case "a":
          return oneOf(loc.meridiems(), 0);
        // weekYear (k)
        case "kkkk":
          return intUnit(four);
        case "kk":
          return intUnit(twoToFour, untruncateYear);
        // weekNumber (W)
        case "W":
          return intUnit(oneOrTwo);
        case "WW":
          return intUnit(two);
        // weekdays
        case "E":
        case "c":
          return intUnit(one);
        case "EEE":
          return oneOf(loc.weekdays("short", !1), 1);
        case "EEEE":
          return oneOf(loc.weekdays("long", !1), 1);
        case "ccc":
          return oneOf(loc.weekdays("short", !0), 1);
        case "cccc":
          return oneOf(loc.weekdays("long", !0), 1);
        // offset/zone
        case "Z":
        case "ZZ":
          return offset(new RegExp(`([+-]${oneOrTwo.source})(?::(${two.source}))?`), 2);
        case "ZZZ":
          return offset(new RegExp(`([+-]${oneOrTwo.source})(${two.source})?`), 2);
        // we don't support ZZZZ (PST) or ZZZZZ (Pacific Standard Time) in parsing
        // because we don't have any way to figure out what they are
        case "z":
          return simple(/[a-z_+-/]{1,256}?/i);
        // this special-case "token" represents a place where a macro-token expanded into a white-space literal
        // in this case we accept any non-newline white-space
        case " ":
          return simple(/[^\S\n\r]/);
        default:
          return literal(t2);
      }
    })(token) || {
      invalidReason: MISSING_FTP
    };
    return unit.token = token, unit;
  }
  var partTypeStyleToTokenVal = {
    year: {
      "2-digit": "yy",
      numeric: "yyyyy"
    },
    month: {
      numeric: "M",
      "2-digit": "MM",
      short: "MMM",
      long: "MMMM"
    },
    day: {
      numeric: "d",
      "2-digit": "dd"
    },
    weekday: {
      short: "EEE",
      long: "EEEE"
    },
    dayperiod: "a",
    dayPeriod: "a",
    hour12: {
      numeric: "h",
      "2-digit": "hh"
    },
    hour24: {
      numeric: "H",
      "2-digit": "HH"
    },
    minute: {
      numeric: "m",
      "2-digit": "mm"
    },
    second: {
      numeric: "s",
      "2-digit": "ss"
    },
    timeZoneName: {
      long: "ZZZZZ",
      short: "ZZZ"
    }
  };
  function tokenForPart(part, formatOpts, resolvedOpts) {
    let { type, value } = part;
    if (type === "literal") {
      let isSpace = /^\s+$/.test(value);
      return {
        literal: !isSpace,
        val: isSpace ? " " : value
      };
    }
    let style = formatOpts[type], actualType = type;
    type === "hour" && (formatOpts.hour12 != null ? actualType = formatOpts.hour12 ? "hour12" : "hour24" : formatOpts.hourCycle != null ? formatOpts.hourCycle === "h11" || formatOpts.hourCycle === "h12" ? actualType = "hour12" : actualType = "hour24" : actualType = resolvedOpts.hour12 ? "hour12" : "hour24");
    let val = partTypeStyleToTokenVal[actualType];
    if (typeof val == "object" && (val = val[style]), val)
      return {
        literal: !1,
        val
      };
  }
  function buildRegex(units) {
    return [`^${units.map((u) => u.regex).reduce((f, r) => `${f}(${r.source})`, "")}$`, units];
  }
  function match(input, regex, handlers) {
    let matches = input.match(regex);
    if (matches) {
      let all = {}, matchIndex = 1;
      for (let i in handlers)
        if (hasOwnProperty(handlers, i)) {
          let h = handlers[i], groups = h.groups ? h.groups + 1 : 1;
          !h.literal && h.token && (all[h.token.val[0]] = h.deser(matches.slice(matchIndex, matchIndex + groups))), matchIndex += groups;
        }
      return [matches, all];
    } else
      return [matches, {}];
  }
  function dateTimeFromMatches(matches) {
    let toField = (token) => {
      switch (token) {
        case "S":
          return "millisecond";
        case "s":
          return "second";
        case "m":
          return "minute";
        case "h":
        case "H":
          return "hour";
        case "d":
          return "day";
        case "o":
          return "ordinal";
        case "L":
        case "M":
          return "month";
        case "y":
          return "year";
        case "E":
        case "c":
          return "weekday";
        case "W":
          return "weekNumber";
        case "k":
          return "weekYear";
        case "q":
          return "quarter";
        default:
          return null;
      }
    }, zone = null, specificOffset;
    return isUndefined(matches.z) || (zone = IANAZone.create(matches.z)), isUndefined(matches.Z) || (zone || (zone = new FixedOffsetZone(matches.Z)), specificOffset = matches.Z), isUndefined(matches.q) || (matches.M = (matches.q - 1) * 3 + 1), isUndefined(matches.h) || (matches.h < 12 && matches.a === 1 ? matches.h += 12 : matches.h === 12 && matches.a === 0 && (matches.h = 0)), matches.G === 0 && matches.y && (matches.y = -matches.y), isUndefined(matches.u) || (matches.S = parseMillis(matches.u)), [Object.keys(matches).reduce((r, k) => {
      let f = toField(k);
      return f && (r[f] = matches[k]), r;
    }, {}), zone, specificOffset];
  }
  var dummyDateTimeCache = null;
  function getDummyDateTime() {
    return dummyDateTimeCache || (dummyDateTimeCache = DateTime.fromMillis(1555555555555)), dummyDateTimeCache;
  }
  function maybeExpandMacroToken(token, locale) {
    if (token.literal)
      return token;
    let formatOpts = Formatter.macroTokenToFormatOpts(token.val), tokens = formatOptsToTokens(formatOpts, locale);
    return tokens == null || tokens.includes(void 0) ? token : tokens;
  }
  function expandMacroTokens(tokens, locale) {
    return Array.prototype.concat(...tokens.map((t2) => maybeExpandMacroToken(t2, locale)));
  }
  var TokenParser = class {
    constructor(locale, format) {
      if (this.locale = locale, this.format = format, this.tokens = expandMacroTokens(Formatter.parseFormat(format), locale), this.units = this.tokens.map((t2) => unitForToken(t2, locale)), this.disqualifyingUnit = this.units.find((t2) => t2.invalidReason), !this.disqualifyingUnit) {
        let [regexString, handlers] = buildRegex(this.units);
        this.regex = RegExp(regexString, "i"), this.handlers = handlers;
      }
    }
    explainFromTokens(input) {
      if (this.isValid) {
        let [rawMatches, matches] = match(input, this.regex, this.handlers), [result, zone, specificOffset] = matches ? dateTimeFromMatches(matches) : [null, null, void 0];
        if (hasOwnProperty(matches, "a") && hasOwnProperty(matches, "H"))
          throw new ConflictingSpecificationError(
            "Can't include meridiem when specifying 24-hour format"
          );
        return {
          input,
          tokens: this.tokens,
          regex: this.regex,
          rawMatches,
          matches,
          result,
          zone,
          specificOffset
        };
      } else
        return { input, tokens: this.tokens, invalidReason: this.invalidReason };
    }
    get isValid() {
      return !this.disqualifyingUnit;
    }
    get invalidReason() {
      return this.disqualifyingUnit ? this.disqualifyingUnit.invalidReason : null;
    }
  };
  function explainFromTokens(locale, input, format) {
    return new TokenParser(locale, format).explainFromTokens(input);
  }
  function parseFromTokens(locale, input, format) {
    let { result, zone, specificOffset, invalidReason } = explainFromTokens(locale, input, format);
    return [result, zone, specificOffset, invalidReason];
  }
  function formatOptsToTokens(formatOpts, locale) {
    if (!formatOpts)
      return null;
    let df = Formatter.create(locale, formatOpts).dtFormatter(getDummyDateTime()), parts = df.formatToParts(), resolvedOpts = df.resolvedOptions();
    return parts.map((p) => tokenForPart(p, formatOpts, resolvedOpts));
  }
  var INVALID = "Invalid DateTime", MAX_DATE = 864e13;
  function unsupportedZone(zone) {
    return new Invalid("unsupported zone", `the zone "${zone.name}" is not supported`);
  }
  function possiblyCachedWeekData(dt) {
    return dt.weekData === null && (dt.weekData = gregorianToWeek(dt.c)), dt.weekData;
  }
  function possiblyCachedLocalWeekData(dt) {
    return dt.localWeekData === null && (dt.localWeekData = gregorianToWeek(
      dt.c,
      dt.loc.getMinDaysInFirstWeek(),
      dt.loc.getStartOfWeek()
    )), dt.localWeekData;
  }
  function clone(inst, alts) {
    let current = {
      ts: inst.ts,
      zone: inst.zone,
      c: inst.c,
      o: inst.o,
      loc: inst.loc,
      invalid: inst.invalid
    };
    return new DateTime({ ...current, ...alts, old: current });
  }
  function fixOffset(localTS, o, tz) {
    let utcGuess = localTS - o * 60 * 1e3, o2 = tz.offset(utcGuess);
    if (o === o2)
      return [utcGuess, o];
    utcGuess -= (o2 - o) * 60 * 1e3;
    let o3 = tz.offset(utcGuess);
    return o2 === o3 ? [utcGuess, o2] : [localTS - Math.min(o2, o3) * 60 * 1e3, Math.max(o2, o3)];
  }
  function tsToObj(ts, offset2) {
    ts += offset2 * 60 * 1e3;
    let d = new Date(ts);
    return {
      year: d.getUTCFullYear(),
      month: d.getUTCMonth() + 1,
      day: d.getUTCDate(),
      hour: d.getUTCHours(),
      minute: d.getUTCMinutes(),
      second: d.getUTCSeconds(),
      millisecond: d.getUTCMilliseconds()
    };
  }
  function objToTS(obj, offset2, zone) {
    return fixOffset(objToLocalTS(obj), offset2, zone);
  }
  function adjustTime(inst, dur) {
    let oPre = inst.o, year = inst.c.year + Math.trunc(dur.years), month = inst.c.month + Math.trunc(dur.months) + Math.trunc(dur.quarters) * 3, c = {
      ...inst.c,
      year,
      month,
      day: Math.min(inst.c.day, daysInMonth(year, month)) + Math.trunc(dur.days) + Math.trunc(dur.weeks) * 7
    }, millisToAdd = Duration.fromObject({
      years: dur.years - Math.trunc(dur.years),
      quarters: dur.quarters - Math.trunc(dur.quarters),
      months: dur.months - Math.trunc(dur.months),
      weeks: dur.weeks - Math.trunc(dur.weeks),
      days: dur.days - Math.trunc(dur.days),
      hours: dur.hours,
      minutes: dur.minutes,
      seconds: dur.seconds,
      milliseconds: dur.milliseconds
    }).as("milliseconds"), localTS = objToLocalTS(c), [ts, o] = fixOffset(localTS, oPre, inst.zone);
    return millisToAdd !== 0 && (ts += millisToAdd, o = inst.zone.offset(ts)), { ts, o };
  }
  function parseDataToDateTime(parsed, parsedZone, opts, format, text, specificOffset) {
    let { setZone, zone } = opts;
    if (parsed && Object.keys(parsed).length !== 0 || parsedZone) {
      let interpretationZone = parsedZone || zone, inst = DateTime.fromObject(parsed, {
        ...opts,
        zone: interpretationZone,
        specificOffset
      });
      return setZone ? inst : inst.setZone(zone);
    } else
      return DateTime.invalid(
        new Invalid("unparsable", `the input "${text}" can't be parsed as ${format}`)
      );
  }
  function toTechFormat(dt, format, allowZ = !0) {
    return dt.isValid ? Formatter.create(Locale.create("en-US"), {
      allowZ,
      forceSimple: !0
    }).formatDateTimeFromString(dt, format) : null;
  }
  function toISODate(o, extended, precision) {
    let longFormat = o.c.year > 9999 || o.c.year < 0, c = "";
    if (longFormat && o.c.year >= 0 && (c += "+"), c += padStart(o.c.year, longFormat ? 6 : 4), precision === "year") return c;
    if (extended) {
      if (c += "-", c += padStart(o.c.month), precision === "month") return c;
      c += "-";
    } else if (c += padStart(o.c.month), precision === "month") return c;
    return c += padStart(o.c.day), c;
  }
  function toISOTime(o, extended, suppressSeconds, suppressMilliseconds, includeOffset, extendedZone, precision) {
    let showSeconds = !suppressSeconds || o.c.millisecond !== 0 || o.c.second !== 0, c = "";
    switch (precision) {
      case "day":
      case "month":
      case "year":
        break;
      default:
        if (c += padStart(o.c.hour), precision === "hour") break;
        if (extended) {
          if (c += ":", c += padStart(o.c.minute), precision === "minute") break;
          showSeconds && (c += ":", c += padStart(o.c.second));
        } else {
          if (c += padStart(o.c.minute), precision === "minute") break;
          showSeconds && (c += padStart(o.c.second));
        }
        if (precision === "second") break;
        showSeconds && (!suppressMilliseconds || o.c.millisecond !== 0) && (c += ".", c += padStart(o.c.millisecond, 3));
    }
    return includeOffset && (o.isOffsetFixed && o.offset === 0 && !extendedZone ? c += "Z" : o.o < 0 ? (c += "-", c += padStart(Math.trunc(-o.o / 60)), c += ":", c += padStart(Math.trunc(-o.o % 60))) : (c += "+", c += padStart(Math.trunc(o.o / 60)), c += ":", c += padStart(Math.trunc(o.o % 60)))), extendedZone && (c += "[" + o.zone.ianaName + "]"), c;
  }
  var defaultUnitValues = {
    month: 1,
    day: 1,
    hour: 0,
    minute: 0,
    second: 0,
    millisecond: 0
  }, defaultWeekUnitValues = {
    weekNumber: 1,
    weekday: 1,
    hour: 0,
    minute: 0,
    second: 0,
    millisecond: 0
  }, defaultOrdinalUnitValues = {
    ordinal: 1,
    hour: 0,
    minute: 0,
    second: 0,
    millisecond: 0
  }, orderedUnits = ["year", "month", "day", "hour", "minute", "second", "millisecond"], orderedWeekUnits = [
    "weekYear",
    "weekNumber",
    "weekday",
    "hour",
    "minute",
    "second",
    "millisecond"
  ], orderedOrdinalUnits = ["year", "ordinal", "hour", "minute", "second", "millisecond"];
  function normalizeUnit(unit) {
    let normalized = {
      year: "year",
      years: "year",
      month: "month",
      months: "month",
      day: "day",
      days: "day",
      hour: "hour",
      hours: "hour",
      minute: "minute",
      minutes: "minute",
      quarter: "quarter",
      quarters: "quarter",
      second: "second",
      seconds: "second",
      millisecond: "millisecond",
      milliseconds: "millisecond",
      weekday: "weekday",
      weekdays: "weekday",
      weeknumber: "weekNumber",
      weeksnumber: "weekNumber",
      weeknumbers: "weekNumber",
      weekyear: "weekYear",
      weekyears: "weekYear",
      ordinal: "ordinal"
    }[unit.toLowerCase()];
    if (!normalized) throw new InvalidUnitError(unit);
    return normalized;
  }
  function normalizeUnitWithLocalWeeks(unit) {
    switch (unit.toLowerCase()) {
      case "localweekday":
      case "localweekdays":
        return "localWeekday";
      case "localweeknumber":
      case "localweeknumbers":
        return "localWeekNumber";
      case "localweekyear":
      case "localweekyears":
        return "localWeekYear";
      default:
        return normalizeUnit(unit);
    }
  }
  function guessOffsetForZone(zone) {
    if (zoneOffsetTs === void 0 && (zoneOffsetTs = Settings.now()), zone.type !== "iana")
      return zone.offset(zoneOffsetTs);
    let zoneName = zone.name, offsetGuess = zoneOffsetGuessCache.get(zoneName);
    return offsetGuess === void 0 && (offsetGuess = zone.offset(zoneOffsetTs), zoneOffsetGuessCache.set(zoneName, offsetGuess)), offsetGuess;
  }
  function quickDT(obj, opts) {
    let zone = normalizeZone(opts.zone, Settings.defaultZone);
    if (!zone.isValid)
      return DateTime.invalid(unsupportedZone(zone));
    let loc = Locale.fromObject(opts), ts, o;
    if (isUndefined(obj.year))
      ts = Settings.now();
    else {
      for (let u of orderedUnits)
        isUndefined(obj[u]) && (obj[u] = defaultUnitValues[u]);
      let invalid = hasInvalidGregorianData(obj) || hasInvalidTimeData(obj);
      if (invalid)
        return DateTime.invalid(invalid);
      let offsetProvis = guessOffsetForZone(zone);
      [ts, o] = objToTS(obj, offsetProvis, zone);
    }
    return new DateTime({ ts, zone, loc, o });
  }
  function diffRelative(start, end, opts) {
    let round = isUndefined(opts.round) ? !0 : opts.round, rounding = isUndefined(opts.rounding) ? "trunc" : opts.rounding, format = (c, unit) => (c = roundTo(c, round || opts.calendary ? 0 : 2, opts.calendary ? "round" : rounding), end.loc.clone(opts).relFormatter(opts).format(c, unit)), differ = (unit) => opts.calendary ? end.hasSame(start, unit) ? 0 : end.startOf(unit).diff(start.startOf(unit), unit).get(unit) : end.diff(start, unit).get(unit);
    if (opts.unit)
      return format(differ(opts.unit), opts.unit);
    for (let unit of opts.units) {
      let count = differ(unit);
      if (Math.abs(count) >= 1)
        return format(count, unit);
    }
    return format(start > end ? -0 : 0, opts.units[opts.units.length - 1]);
  }
  function lastOpts(argList) {
    let opts = {}, args;
    return argList.length > 0 && typeof argList[argList.length - 1] == "object" ? (opts = argList[argList.length - 1], args = Array.from(argList).slice(0, argList.length - 1)) : args = Array.from(argList), [opts, args];
  }
  var zoneOffsetTs, zoneOffsetGuessCache = /* @__PURE__ */ new Map(), DateTime = class _DateTime {
    /**
     * @access private
     */
    constructor(config) {
      let zone = config.zone || Settings.defaultZone, invalid = config.invalid || (Number.isNaN(config.ts) ? new Invalid("invalid input") : null) || (zone.isValid ? null : unsupportedZone(zone));
      this.ts = isUndefined(config.ts) ? Settings.now() : config.ts;
      let c = null, o = null;
      if (!invalid)
        if (config.old && config.old.ts === this.ts && config.old.zone.equals(zone))
          [c, o] = [config.old.c, config.old.o];
        else {
          let ot = isNumber(config.o) && !config.old ? config.o : zone.offset(this.ts);
          c = tsToObj(this.ts, ot), invalid = Number.isNaN(c.year) ? new Invalid("invalid input") : null, c = invalid ? null : c, o = invalid ? null : ot;
        }
      this._zone = zone, this.loc = config.loc || Locale.create(), this.invalid = invalid, this.weekData = null, this.localWeekData = null, this.c = c, this.o = o, this.isLuxonDateTime = !0;
    }
    // CONSTRUCT
    /**
     * Create a DateTime for the current instant, in the system's time zone.
     *
     * Use Settings to override these default values if needed.
     * @example DateTime.now().toISO() //~> now in the ISO format
     * @return {DateTime}
     */
    static now() {
      return new _DateTime({});
    }
    /**
     * Create a local DateTime
     * @param {number} [year] - The calendar year. If omitted (as in, call `local()` with no arguments), the current time will be used
     * @param {number} [month=1] - The month, 1-indexed
     * @param {number} [day=1] - The day of the month, 1-indexed
     * @param {number} [hour=0] - The hour of the day, in 24-hour time
     * @param {number} [minute=0] - The minute of the hour, meaning a number between 0 and 59
     * @param {number} [second=0] - The second of the minute, meaning a number between 0 and 59
     * @param {number} [millisecond=0] - The millisecond of the second, meaning a number between 0 and 999
     * @example DateTime.local()                                  //~> now
     * @example DateTime.local({ zone: "America/New_York" })      //~> now, in US east coast time
     * @example DateTime.local(2017)                              //~> 2017-01-01T00:00:00
     * @example DateTime.local(2017, 3)                           //~> 2017-03-01T00:00:00
     * @example DateTime.local(2017, 3, 12, { locale: "fr" })     //~> 2017-03-12T00:00:00, with a French locale
     * @example DateTime.local(2017, 3, 12, 5)                    //~> 2017-03-12T05:00:00
     * @example DateTime.local(2017, 3, 12, 5, { zone: "utc" })   //~> 2017-03-12T05:00:00, in UTC
     * @example DateTime.local(2017, 3, 12, 5, 45)                //~> 2017-03-12T05:45:00
     * @example DateTime.local(2017, 3, 12, 5, 45, 10)            //~> 2017-03-12T05:45:10
     * @example DateTime.local(2017, 3, 12, 5, 45, 10, 765)       //~> 2017-03-12T05:45:10.765
     * @return {DateTime}
     */
    static local() {
      let [opts, args] = lastOpts(arguments), [year, month, day, hour, minute, second, millisecond] = args;
      return quickDT({ year, month, day, hour, minute, second, millisecond }, opts);
    }
    /**
     * Create a DateTime in UTC
     * @param {number} [year] - The calendar year. If omitted (as in, call `utc()` with no arguments), the current time will be used
     * @param {number} [month=1] - The month, 1-indexed
     * @param {number} [day=1] - The day of the month
     * @param {number} [hour=0] - The hour of the day, in 24-hour time
     * @param {number} [minute=0] - The minute of the hour, meaning a number between 0 and 59
     * @param {number} [second=0] - The second of the minute, meaning a number between 0 and 59
     * @param {number} [millisecond=0] - The millisecond of the second, meaning a number between 0 and 999
     * @param {Object} options - configuration options for the DateTime
     * @param {string} [options.locale] - a locale to set on the resulting DateTime instance
     * @param {string} [options.outputCalendar] - the output calendar to set on the resulting DateTime instance
     * @param {string} [options.numberingSystem] - the numbering system to set on the resulting DateTime instance
     * @param {string} [options.weekSettings] - the week settings to set on the resulting DateTime instance
     * @example DateTime.utc()                                              //~> now
     * @example DateTime.utc(2017)                                          //~> 2017-01-01T00:00:00Z
     * @example DateTime.utc(2017, 3)                                       //~> 2017-03-01T00:00:00Z
     * @example DateTime.utc(2017, 3, 12)                                   //~> 2017-03-12T00:00:00Z
     * @example DateTime.utc(2017, 3, 12, 5)                                //~> 2017-03-12T05:00:00Z
     * @example DateTime.utc(2017, 3, 12, 5, 45)                            //~> 2017-03-12T05:45:00Z
     * @example DateTime.utc(2017, 3, 12, 5, 45, { locale: "fr" })          //~> 2017-03-12T05:45:00Z with a French locale
     * @example DateTime.utc(2017, 3, 12, 5, 45, 10)                        //~> 2017-03-12T05:45:10Z
     * @example DateTime.utc(2017, 3, 12, 5, 45, 10, 765, { locale: "fr" }) //~> 2017-03-12T05:45:10.765Z with a French locale
     * @return {DateTime}
     */
    static utc() {
      let [opts, args] = lastOpts(arguments), [year, month, day, hour, minute, second, millisecond] = args;
      return opts.zone = FixedOffsetZone.utcInstance, quickDT({ year, month, day, hour, minute, second, millisecond }, opts);
    }
    /**
     * Create a DateTime from a JavaScript Date object. Uses the default zone.
     * @param {Date} date - a JavaScript Date object
     * @param {Object} options - configuration options for the DateTime
     * @param {string|Zone} [options.zone='local'] - the zone to place the DateTime into
     * @return {DateTime}
     */
    static fromJSDate(date, options = {}) {
      let ts = isDate(date) ? date.valueOf() : NaN;
      if (Number.isNaN(ts))
        return _DateTime.invalid("invalid input");
      let zoneToUse = normalizeZone(options.zone, Settings.defaultZone);
      return zoneToUse.isValid ? new _DateTime({
        ts,
        zone: zoneToUse,
        loc: Locale.fromObject(options)
      }) : _DateTime.invalid(unsupportedZone(zoneToUse));
    }
    /**
     * Create a DateTime from a number of milliseconds since the epoch (meaning since 1 January 1970 00:00:00 UTC). Uses the default zone.
     * @param {number} milliseconds - a number of milliseconds since 1970 UTC
     * @param {Object} options - configuration options for the DateTime
     * @param {string|Zone} [options.zone='local'] - the zone to place the DateTime into
     * @param {string} [options.locale] - a locale to set on the resulting DateTime instance
     * @param {string} options.outputCalendar - the output calendar to set on the resulting DateTime instance
     * @param {string} options.numberingSystem - the numbering system to set on the resulting DateTime instance
     * @param {string} options.weekSettings - the week settings to set on the resulting DateTime instance
     * @return {DateTime}
     */
    static fromMillis(milliseconds, options = {}) {
      if (isNumber(milliseconds))
        return milliseconds < -MAX_DATE || milliseconds > MAX_DATE ? _DateTime.invalid("Timestamp out of range") : new _DateTime({
          ts: milliseconds,
          zone: normalizeZone(options.zone, Settings.defaultZone),
          loc: Locale.fromObject(options)
        });
      throw new InvalidArgumentError(
        `fromMillis requires a numerical input, but received a ${typeof milliseconds} with value ${milliseconds}`
      );
    }
    /**
     * Create a DateTime from a number of seconds since the epoch (meaning since 1 January 1970 00:00:00 UTC). Uses the default zone.
     * @param {number} seconds - a number of seconds since 1970 UTC
     * @param {Object} options - configuration options for the DateTime
     * @param {string|Zone} [options.zone='local'] - the zone to place the DateTime into
     * @param {string} [options.locale] - a locale to set on the resulting DateTime instance
     * @param {string} options.outputCalendar - the output calendar to set on the resulting DateTime instance
     * @param {string} options.numberingSystem - the numbering system to set on the resulting DateTime instance
     * @param {string} options.weekSettings - the week settings to set on the resulting DateTime instance
     * @return {DateTime}
     */
    static fromSeconds(seconds, options = {}) {
      if (isNumber(seconds))
        return new _DateTime({
          ts: seconds * 1e3,
          zone: normalizeZone(options.zone, Settings.defaultZone),
          loc: Locale.fromObject(options)
        });
      throw new InvalidArgumentError("fromSeconds requires a numerical input");
    }
    /**
     * Create a DateTime from a JavaScript object with keys like 'year' and 'hour' with reasonable defaults.
     * @param {Object} obj - the object to create the DateTime from
     * @param {number} obj.year - a year, such as 1987
     * @param {number} obj.month - a month, 1-12
     * @param {number} obj.day - a day of the month, 1-31, depending on the month
     * @param {number} obj.ordinal - day of the year, 1-365 or 366
     * @param {number} obj.weekYear - an ISO week year
     * @param {number} obj.weekNumber - an ISO week number, between 1 and 52 or 53, depending on the year
     * @param {number} obj.weekday - an ISO weekday, 1-7, where 1 is Monday and 7 is Sunday
     * @param {number} obj.localWeekYear - a week year, according to the locale
     * @param {number} obj.localWeekNumber - a week number, between 1 and 52 or 53, depending on the year, according to the locale
     * @param {number} obj.localWeekday - a weekday, 1-7, where 1 is the first and 7 is the last day of the week, according to the locale
     * @param {number} obj.hour - hour of the day, 0-23
     * @param {number} obj.minute - minute of the hour, 0-59
     * @param {number} obj.second - second of the minute, 0-59
     * @param {number} obj.millisecond - millisecond of the second, 0-999
     * @param {Object} opts - options for creating this DateTime
     * @param {string|Zone} [opts.zone='local'] - interpret the numbers in the context of a particular zone. Can take any value taken as the first argument to setZone()
     * @param {string} [opts.locale='system\'s locale'] - a locale to set on the resulting DateTime instance
     * @param {string} opts.outputCalendar - the output calendar to set on the resulting DateTime instance
     * @param {string} opts.numberingSystem - the numbering system to set on the resulting DateTime instance
     * @param {string} opts.weekSettings - the week settings to set on the resulting DateTime instance
     * @example DateTime.fromObject({ year: 1982, month: 5, day: 25}).toISODate() //=> '1982-05-25'
     * @example DateTime.fromObject({ year: 1982 }).toISODate() //=> '1982-01-01'
     * @example DateTime.fromObject({ hour: 10, minute: 26, second: 6 }) //~> today at 10:26:06
     * @example DateTime.fromObject({ hour: 10, minute: 26, second: 6 }, { zone: 'utc' }),
     * @example DateTime.fromObject({ hour: 10, minute: 26, second: 6 }, { zone: 'local' })
     * @example DateTime.fromObject({ hour: 10, minute: 26, second: 6 }, { zone: 'America/New_York' })
     * @example DateTime.fromObject({ weekYear: 2016, weekNumber: 2, weekday: 3 }).toISODate() //=> '2016-01-13'
     * @example DateTime.fromObject({ localWeekYear: 2022, localWeekNumber: 1, localWeekday: 1 }, { locale: "en-US" }).toISODate() //=> '2021-12-26'
     * @return {DateTime}
     */
    static fromObject(obj, opts = {}) {
      obj = obj || {};
      let zoneToUse = normalizeZone(opts.zone, Settings.defaultZone);
      if (!zoneToUse.isValid)
        return _DateTime.invalid(unsupportedZone(zoneToUse));
      let loc = Locale.fromObject(opts), normalized = normalizeObject(obj, normalizeUnitWithLocalWeeks), { minDaysInFirstWeek, startOfWeek } = usesLocalWeekValues(normalized, loc), tsNow = Settings.now(), offsetProvis = isUndefined(opts.specificOffset) ? zoneToUse.offset(tsNow) : opts.specificOffset, containsOrdinal = !isUndefined(normalized.ordinal), containsGregorYear = !isUndefined(normalized.year), containsGregorMD = !isUndefined(normalized.month) || !isUndefined(normalized.day), containsGregor = containsGregorYear || containsGregorMD, definiteWeekDef = normalized.weekYear || normalized.weekNumber;
      if ((containsGregor || containsOrdinal) && definiteWeekDef)
        throw new ConflictingSpecificationError(
          "Can't mix weekYear/weekNumber units with year/month/day or ordinals"
        );
      if (containsGregorMD && containsOrdinal)
        throw new ConflictingSpecificationError("Can't mix ordinal dates with month/day");
      let useWeekData = definiteWeekDef || normalized.weekday && !containsGregor, units, defaultValues, objNow = tsToObj(tsNow, offsetProvis);
      useWeekData ? (units = orderedWeekUnits, defaultValues = defaultWeekUnitValues, objNow = gregorianToWeek(objNow, minDaysInFirstWeek, startOfWeek)) : containsOrdinal ? (units = orderedOrdinalUnits, defaultValues = defaultOrdinalUnitValues, objNow = gregorianToOrdinal(objNow)) : (units = orderedUnits, defaultValues = defaultUnitValues);
      let foundFirst = !1;
      for (let u of units) {
        let v = normalized[u];
        isUndefined(v) ? foundFirst ? normalized[u] = defaultValues[u] : normalized[u] = objNow[u] : foundFirst = !0;
      }
      let higherOrderInvalid = useWeekData ? hasInvalidWeekData(normalized, minDaysInFirstWeek, startOfWeek) : containsOrdinal ? hasInvalidOrdinalData(normalized) : hasInvalidGregorianData(normalized), invalid = higherOrderInvalid || hasInvalidTimeData(normalized);
      if (invalid)
        return _DateTime.invalid(invalid);
      let gregorian = useWeekData ? weekToGregorian(normalized, minDaysInFirstWeek, startOfWeek) : containsOrdinal ? ordinalToGregorian(normalized) : normalized, [tsFinal, offsetFinal] = objToTS(gregorian, offsetProvis, zoneToUse), inst = new _DateTime({
        ts: tsFinal,
        zone: zoneToUse,
        o: offsetFinal,
        loc
      });
      return normalized.weekday && containsGregor && obj.weekday !== inst.weekday ? _DateTime.invalid(
        "mismatched weekday",
        `you can't specify both a weekday of ${normalized.weekday} and a date of ${inst.toISO()}`
      ) : inst.isValid ? inst : _DateTime.invalid(inst.invalid);
    }
    /**
     * Create a DateTime from an ISO 8601 string
     * @param {string} text - the ISO string
     * @param {Object} opts - options to affect the creation
     * @param {string|Zone} [opts.zone='local'] - use this zone if no offset is specified in the input string itself. Will also convert the time to this zone
     * @param {boolean} [opts.setZone=false] - override the zone with a fixed-offset zone specified in the string itself, if it specifies one
     * @param {string} [opts.locale='system's locale'] - a locale to set on the resulting DateTime instance
     * @param {string} [opts.outputCalendar] - the output calendar to set on the resulting DateTime instance
     * @param {string} [opts.numberingSystem] - the numbering system to set on the resulting DateTime instance
     * @param {string} [opts.weekSettings] - the week settings to set on the resulting DateTime instance
     * @example DateTime.fromISO('2016-05-25T09:08:34.123')
     * @example DateTime.fromISO('2016-05-25T09:08:34.123+06:00')
     * @example DateTime.fromISO('2016-05-25T09:08:34.123+06:00', {setZone: true})
     * @example DateTime.fromISO('2016-05-25T09:08:34.123', {zone: 'utc'})
     * @example DateTime.fromISO('2016-W05-4')
     * @return {DateTime}
     */
    static fromISO(text, opts = {}) {
      let [vals, parsedZone] = parseISODate(text);
      return parseDataToDateTime(vals, parsedZone, opts, "ISO 8601", text);
    }
    /**
     * Create a DateTime from an RFC 2822 string
     * @param {string} text - the RFC 2822 string
     * @param {Object} opts - options to affect the creation
     * @param {string|Zone} [opts.zone='local'] - convert the time to this zone. Since the offset is always specified in the string itself, this has no effect on the interpretation of string, merely the zone the resulting DateTime is expressed in.
     * @param {boolean} [opts.setZone=false] - override the zone with a fixed-offset zone specified in the string itself, if it specifies one
     * @param {string} [opts.locale='system's locale'] - a locale to set on the resulting DateTime instance
     * @param {string} opts.outputCalendar - the output calendar to set on the resulting DateTime instance
     * @param {string} opts.numberingSystem - the numbering system to set on the resulting DateTime instance
     * @param {string} opts.weekSettings - the week settings to set on the resulting DateTime instance
     * @example DateTime.fromRFC2822('25 Nov 2016 13:23:12 GMT')
     * @example DateTime.fromRFC2822('Fri, 25 Nov 2016 13:23:12 +0600')
     * @example DateTime.fromRFC2822('25 Nov 2016 13:23 Z')
     * @return {DateTime}
     */
    static fromRFC2822(text, opts = {}) {
      let [vals, parsedZone] = parseRFC2822Date(text);
      return parseDataToDateTime(vals, parsedZone, opts, "RFC 2822", text);
    }
    /**
     * Create a DateTime from an HTTP header date
     * @see https://www.w3.org/Protocols/rfc2616/rfc2616-sec3.html#sec3.3.1
     * @param {string} text - the HTTP header date
     * @param {Object} opts - options to affect the creation
     * @param {string|Zone} [opts.zone='local'] - convert the time to this zone. Since HTTP dates are always in UTC, this has no effect on the interpretation of string, merely the zone the resulting DateTime is expressed in.
     * @param {boolean} [opts.setZone=false] - override the zone with the fixed-offset zone specified in the string. For HTTP dates, this is always UTC, so this option is equivalent to setting the `zone` option to 'utc', but this option is included for consistency with similar methods.
     * @param {string} [opts.locale='system's locale'] - a locale to set on the resulting DateTime instance
     * @param {string} opts.outputCalendar - the output calendar to set on the resulting DateTime instance
     * @param {string} opts.numberingSystem - the numbering system to set on the resulting DateTime instance
     * @param {string} opts.weekSettings - the week settings to set on the resulting DateTime instance
     * @example DateTime.fromHTTP('Sun, 06 Nov 1994 08:49:37 GMT')
     * @example DateTime.fromHTTP('Sunday, 06-Nov-94 08:49:37 GMT')
     * @example DateTime.fromHTTP('Sun Nov  6 08:49:37 1994')
     * @return {DateTime}
     */
    static fromHTTP(text, opts = {}) {
      let [vals, parsedZone] = parseHTTPDate(text);
      return parseDataToDateTime(vals, parsedZone, opts, "HTTP", opts);
    }
    /**
     * Create a DateTime from an input string and format string.
     * Defaults to en-US if no locale has been specified, regardless of the system's locale. For a table of tokens and their interpretations, see [here](https://moment.github.io/luxon/#/parsing?id=table-of-tokens).
     * @param {string} text - the string to parse
     * @param {string} fmt - the format the string is expected to be in (see the link below for the formats)
     * @param {Object} opts - options to affect the creation
     * @param {string|Zone} [opts.zone='local'] - use this zone if no offset is specified in the input string itself. Will also convert the DateTime to this zone
     * @param {boolean} [opts.setZone=false] - override the zone with a zone specified in the string itself, if it specifies one
     * @param {string} [opts.locale='en-US'] - a locale string to use when parsing. Will also set the DateTime to this locale
     * @param {string} opts.numberingSystem - the numbering system to use when parsing. Will also set the resulting DateTime to this numbering system
     * @param {string} opts.weekSettings - the week settings to set on the resulting DateTime instance
     * @param {string} opts.outputCalendar - the output calendar to set on the resulting DateTime instance
     * @return {DateTime}
     */
    static fromFormat(text, fmt, opts = {}) {
      if (isUndefined(text) || isUndefined(fmt))
        throw new InvalidArgumentError("fromFormat requires an input string and a format");
      let { locale = null, numberingSystem = null } = opts, localeToUse = Locale.fromOpts({
        locale,
        numberingSystem,
        defaultToEN: !0
      }), [vals, parsedZone, specificOffset, invalid] = parseFromTokens(localeToUse, text, fmt);
      return invalid ? _DateTime.invalid(invalid) : parseDataToDateTime(vals, parsedZone, opts, `format ${fmt}`, text, specificOffset);
    }
    /**
     * @deprecated use fromFormat instead
     */
    static fromString(text, fmt, opts = {}) {
      return _DateTime.fromFormat(text, fmt, opts);
    }
    /**
     * Create a DateTime from a SQL date, time, or datetime
     * Defaults to en-US if no locale has been specified, regardless of the system's locale
     * @param {string} text - the string to parse
     * @param {Object} opts - options to affect the creation
     * @param {string|Zone} [opts.zone='local'] - use this zone if no offset is specified in the input string itself. Will also convert the DateTime to this zone
     * @param {boolean} [opts.setZone=false] - override the zone with a zone specified in the string itself, if it specifies one
     * @param {string} [opts.locale='en-US'] - a locale string to use when parsing. Will also set the DateTime to this locale
     * @param {string} opts.numberingSystem - the numbering system to use when parsing. Will also set the resulting DateTime to this numbering system
     * @param {string} opts.weekSettings - the week settings to set on the resulting DateTime instance
     * @param {string} opts.outputCalendar - the output calendar to set on the resulting DateTime instance
     * @example DateTime.fromSQL('2017-05-15')
     * @example DateTime.fromSQL('2017-05-15 09:12:34')
     * @example DateTime.fromSQL('2017-05-15 09:12:34.342')
     * @example DateTime.fromSQL('2017-05-15 09:12:34.342+06:00')
     * @example DateTime.fromSQL('2017-05-15 09:12:34.342 America/Los_Angeles')
     * @example DateTime.fromSQL('2017-05-15 09:12:34.342 America/Los_Angeles', { setZone: true })
     * @example DateTime.fromSQL('2017-05-15 09:12:34.342', { zone: 'America/Los_Angeles' })
     * @example DateTime.fromSQL('09:12:34.342')
     * @return {DateTime}
     */
    static fromSQL(text, opts = {}) {
      let [vals, parsedZone] = parseSQL(text);
      return parseDataToDateTime(vals, parsedZone, opts, "SQL", text);
    }
    /**
     * Create an invalid DateTime.
     * @param {string} reason - simple string of why this DateTime is invalid. Should not contain parameters or anything else data-dependent.
     * @param {string} [explanation=null] - longer explanation, may include parameters and other useful debugging information
     * @return {DateTime}
     */
    static invalid(reason, explanation = null) {
      if (!reason)
        throw new InvalidArgumentError("need to specify a reason the DateTime is invalid");
      let invalid = reason instanceof Invalid ? reason : new Invalid(reason, explanation);
      if (Settings.throwOnInvalid)
        throw new InvalidDateTimeError(invalid);
      return new _DateTime({ invalid });
    }
    /**
     * Check if an object is an instance of DateTime. Works across context boundaries
     * @param {object} o
     * @return {boolean}
     */
    static isDateTime(o) {
      return o && o.isLuxonDateTime || !1;
    }
    /**
     * Produce the format string for a set of options
     * @param formatOpts
     * @param localeOpts
     * @returns {string}
     */
    static parseFormatForOpts(formatOpts, localeOpts = {}) {
      let tokenList = formatOptsToTokens(formatOpts, Locale.fromObject(localeOpts));
      return tokenList ? tokenList.map((t2) => t2 ? t2.val : null).join("") : null;
    }
    /**
     * Produce the the fully expanded format token for the locale
     * Does NOT quote characters, so quoted tokens will not round trip correctly
     * @param fmt
     * @param localeOpts
     * @returns {string}
     */
    static expandFormat(fmt, localeOpts = {}) {
      return expandMacroTokens(Formatter.parseFormat(fmt), Locale.fromObject(localeOpts)).map((t2) => t2.val).join("");
    }
    static resetCache() {
      zoneOffsetTs = void 0, zoneOffsetGuessCache.clear();
    }
    // INFO
    /**
     * Get the value of unit.
     * @param {string} unit - a unit such as 'minute' or 'day'
     * @example DateTime.local(2017, 7, 4).get('month'); //=> 7
     * @example DateTime.local(2017, 7, 4).get('day'); //=> 4
     * @return {number}
     */
    get(unit) {
      return this[unit];
    }
    /**
     * Returns whether the DateTime is valid. Invalid DateTimes occur when:
     * * The DateTime was created from invalid calendar information, such as the 13th month or February 30
     * * The DateTime was created by an operation on another invalid date
     * @type {boolean}
     */
    get isValid() {
      return this.invalid === null;
    }
    /**
     * Returns an error code if this DateTime is invalid, or null if the DateTime is valid
     * @type {string}
     */
    get invalidReason() {
      return this.invalid ? this.invalid.reason : null;
    }
    /**
     * Returns an explanation of why this DateTime became invalid, or null if the DateTime is valid
     * @type {string}
     */
    get invalidExplanation() {
      return this.invalid ? this.invalid.explanation : null;
    }
    /**
     * Get the locale of a DateTime, such 'en-GB'. The locale is used when formatting the DateTime
     *
     * @type {string}
     */
    get locale() {
      return this.isValid ? this.loc.locale : null;
    }
    /**
     * Get the numbering system of a DateTime, such 'beng'. The numbering system is used when formatting the DateTime
     *
     * @type {string}
     */
    get numberingSystem() {
      return this.isValid ? this.loc.numberingSystem : null;
    }
    /**
     * Get the output calendar of a DateTime, such 'islamic'. The output calendar is used when formatting the DateTime
     *
     * @type {string}
     */
    get outputCalendar() {
      return this.isValid ? this.loc.outputCalendar : null;
    }
    /**
     * Get the time zone associated with this DateTime.
     * @type {Zone}
     */
    get zone() {
      return this._zone;
    }
    /**
     * Get the name of the time zone.
     * @type {string}
     */
    get zoneName() {
      return this.isValid ? this.zone.name : null;
    }
    /**
     * Get the year
     * @example DateTime.local(2017, 5, 25).year //=> 2017
     * @type {number}
     */
    get year() {
      return this.isValid ? this.c.year : NaN;
    }
    /**
     * Get the quarter
     * @example DateTime.local(2017, 5, 25).quarter //=> 2
     * @type {number}
     */
    get quarter() {
      return this.isValid ? Math.ceil(this.c.month / 3) : NaN;
    }
    /**
     * Get the month (1-12).
     * @example DateTime.local(2017, 5, 25).month //=> 5
     * @type {number}
     */
    get month() {
      return this.isValid ? this.c.month : NaN;
    }
    /**
     * Get the day of the month (1-30ish).
     * @example DateTime.local(2017, 5, 25).day //=> 25
     * @type {number}
     */
    get day() {
      return this.isValid ? this.c.day : NaN;
    }
    /**
     * Get the hour of the day (0-23).
     * @example DateTime.local(2017, 5, 25, 9).hour //=> 9
     * @type {number}
     */
    get hour() {
      return this.isValid ? this.c.hour : NaN;
    }
    /**
     * Get the minute of the hour (0-59).
     * @example DateTime.local(2017, 5, 25, 9, 30).minute //=> 30
     * @type {number}
     */
    get minute() {
      return this.isValid ? this.c.minute : NaN;
    }
    /**
     * Get the second of the minute (0-59).
     * @example DateTime.local(2017, 5, 25, 9, 30, 52).second //=> 52
     * @type {number}
     */
    get second() {
      return this.isValid ? this.c.second : NaN;
    }
    /**
     * Get the millisecond of the second (0-999).
     * @example DateTime.local(2017, 5, 25, 9, 30, 52, 654).millisecond //=> 654
     * @type {number}
     */
    get millisecond() {
      return this.isValid ? this.c.millisecond : NaN;
    }
    /**
     * Get the week year
     * @see https://en.wikipedia.org/wiki/ISO_week_date
     * @example DateTime.local(2014, 12, 31).weekYear //=> 2015
     * @type {number}
     */
    get weekYear() {
      return this.isValid ? possiblyCachedWeekData(this).weekYear : NaN;
    }
    /**
     * Get the week number of the week year (1-52ish).
     * @see https://en.wikipedia.org/wiki/ISO_week_date
     * @example DateTime.local(2017, 5, 25).weekNumber //=> 21
     * @type {number}
     */
    get weekNumber() {
      return this.isValid ? possiblyCachedWeekData(this).weekNumber : NaN;
    }
    /**
     * Get the day of the week.
     * 1 is Monday and 7 is Sunday
     * @see https://en.wikipedia.org/wiki/ISO_week_date
     * @example DateTime.local(2014, 11, 31).weekday //=> 4
     * @type {number}
     */
    get weekday() {
      return this.isValid ? possiblyCachedWeekData(this).weekday : NaN;
    }
    /**
     * Returns true if this date is on a weekend according to the locale, false otherwise
     * @returns {boolean}
     */
    get isWeekend() {
      return this.isValid && this.loc.getWeekendDays().includes(this.weekday);
    }
    /**
     * Get the day of the week according to the locale.
     * 1 is the first day of the week and 7 is the last day of the week.
     * If the locale assigns Sunday as the first day of the week, then a date which is a Sunday will return 1,
     * @returns {number}
     */
    get localWeekday() {
      return this.isValid ? possiblyCachedLocalWeekData(this).weekday : NaN;
    }
    /**
     * Get the week number of the week year according to the locale. Different locales assign week numbers differently,
     * because the week can start on different days of the week (see localWeekday) and because a different number of days
     * is required for a week to count as the first week of a year.
     * @returns {number}
     */
    get localWeekNumber() {
      return this.isValid ? possiblyCachedLocalWeekData(this).weekNumber : NaN;
    }
    /**
     * Get the week year according to the locale. Different locales assign week numbers (and therefor week years)
     * differently, see localWeekNumber.
     * @returns {number}
     */
    get localWeekYear() {
      return this.isValid ? possiblyCachedLocalWeekData(this).weekYear : NaN;
    }
    /**
     * Get the ordinal (meaning the day of the year)
     * @example DateTime.local(2017, 5, 25).ordinal //=> 145
     * @type {number|DateTime}
     */
    get ordinal() {
      return this.isValid ? gregorianToOrdinal(this.c).ordinal : NaN;
    }
    /**
     * Get the human readable short month name, such as 'Oct'.
     * Defaults to the system's locale if no locale has been specified
     * @example DateTime.local(2017, 10, 30).monthShort //=> Oct
     * @type {string}
     */
    get monthShort() {
      return this.isValid ? Info.months("short", { locObj: this.loc })[this.month - 1] : null;
    }
    /**
     * Get the human readable long month name, such as 'October'.
     * Defaults to the system's locale if no locale has been specified
     * @example DateTime.local(2017, 10, 30).monthLong //=> October
     * @type {string}
     */
    get monthLong() {
      return this.isValid ? Info.months("long", { locObj: this.loc })[this.month - 1] : null;
    }
    /**
     * Get the human readable short weekday, such as 'Mon'.
     * Defaults to the system's locale if no locale has been specified
     * @example DateTime.local(2017, 10, 30).weekdayShort //=> Mon
     * @type {string}
     */
    get weekdayShort() {
      return this.isValid ? Info.weekdays("short", { locObj: this.loc })[this.weekday - 1] : null;
    }
    /**
     * Get the human readable long weekday, such as 'Monday'.
     * Defaults to the system's locale if no locale has been specified
     * @example DateTime.local(2017, 10, 30).weekdayLong //=> Monday
     * @type {string}
     */
    get weekdayLong() {
      return this.isValid ? Info.weekdays("long", { locObj: this.loc })[this.weekday - 1] : null;
    }
    /**
     * Get the UTC offset of this DateTime in minutes
     * @example DateTime.now().offset //=> -240
     * @example DateTime.utc().offset //=> 0
     * @type {number}
     */
    get offset() {
      return this.isValid ? +this.o : NaN;
    }
    /**
     * Get the short human name for the zone's current offset, for example "EST" or "EDT".
     * Defaults to the system's locale if no locale has been specified
     * @type {string}
     */
    get offsetNameShort() {
      return this.isValid ? this.zone.offsetName(this.ts, {
        format: "short",
        locale: this.locale
      }) : null;
    }
    /**
     * Get the long human name for the zone's current offset, for example "Eastern Standard Time" or "Eastern Daylight Time".
     * Defaults to the system's locale if no locale has been specified
     * @type {string}
     */
    get offsetNameLong() {
      return this.isValid ? this.zone.offsetName(this.ts, {
        format: "long",
        locale: this.locale
      }) : null;
    }
    /**
     * Get whether this zone's offset ever changes, as in a DST.
     * @type {boolean}
     */
    get isOffsetFixed() {
      return this.isValid ? this.zone.isUniversal : null;
    }
    /**
     * Get whether the DateTime is in a DST.
     * @type {boolean}
     */
    get isInDST() {
      return this.isOffsetFixed ? !1 : this.offset > this.set({ month: 1, day: 1 }).offset || this.offset > this.set({ month: 5 }).offset;
    }
    /**
     * Get those DateTimes which have the same local time as this DateTime, but a different offset from UTC
     * in this DateTime's zone. During DST changes local time can be ambiguous, for example
     * `2023-10-29T02:30:00` in `Europe/Berlin` can have offset `+01:00` or `+02:00`.
     * This method will return both possible DateTimes if this DateTime's local time is ambiguous.
     * @returns {DateTime[]}
     */
    getPossibleOffsets() {
      if (!this.isValid || this.isOffsetFixed)
        return [this];
      let dayMs = 864e5, minuteMs = 6e4, localTS = objToLocalTS(this.c), oEarlier = this.zone.offset(localTS - dayMs), oLater = this.zone.offset(localTS + dayMs), o1 = this.zone.offset(localTS - oEarlier * minuteMs), o2 = this.zone.offset(localTS - oLater * minuteMs);
      if (o1 === o2)
        return [this];
      let ts1 = localTS - o1 * minuteMs, ts2 = localTS - o2 * minuteMs, c1 = tsToObj(ts1, o1), c2 = tsToObj(ts2, o2);
      return c1.hour === c2.hour && c1.minute === c2.minute && c1.second === c2.second && c1.millisecond === c2.millisecond ? [clone(this, { ts: ts1 }), clone(this, { ts: ts2 })] : [this];
    }
    /**
     * Returns true if this DateTime is in a leap year, false otherwise
     * @example DateTime.local(2016).isInLeapYear //=> true
     * @example DateTime.local(2013).isInLeapYear //=> false
     * @type {boolean}
     */
    get isInLeapYear() {
      return isLeapYear(this.year);
    }
    /**
     * Returns the number of days in this DateTime's month
     * @example DateTime.local(2016, 2).daysInMonth //=> 29
     * @example DateTime.local(2016, 3).daysInMonth //=> 31
     * @type {number}
     */
    get daysInMonth() {
      return daysInMonth(this.year, this.month);
    }
    /**
     * Returns the number of days in this DateTime's year
     * @example DateTime.local(2016).daysInYear //=> 366
     * @example DateTime.local(2013).daysInYear //=> 365
     * @type {number}
     */
    get daysInYear() {
      return this.isValid ? daysInYear(this.year) : NaN;
    }
    /**
     * Returns the number of weeks in this DateTime's year
     * @see https://en.wikipedia.org/wiki/ISO_week_date
     * @example DateTime.local(2004).weeksInWeekYear //=> 53
     * @example DateTime.local(2013).weeksInWeekYear //=> 52
     * @type {number}
     */
    get weeksInWeekYear() {
      return this.isValid ? weeksInWeekYear(this.weekYear) : NaN;
    }
    /**
     * Returns the number of weeks in this DateTime's local week year
     * @example DateTime.local(2020, 6, {locale: 'en-US'}).weeksInLocalWeekYear //=> 52
     * @example DateTime.local(2020, 6, {locale: 'de-DE'}).weeksInLocalWeekYear //=> 53
     * @type {number}
     */
    get weeksInLocalWeekYear() {
      return this.isValid ? weeksInWeekYear(
        this.localWeekYear,
        this.loc.getMinDaysInFirstWeek(),
        this.loc.getStartOfWeek()
      ) : NaN;
    }
    /**
     * Returns the resolved Intl options for this DateTime.
     * This is useful in understanding the behavior of formatting methods
     * @param {Object} opts - the same options as toLocaleString
     * @return {Object}
     */
    resolvedLocaleOptions(opts = {}) {
      let { locale, numberingSystem, calendar } = Formatter.create(
        this.loc.clone(opts),
        opts
      ).resolvedOptions(this);
      return { locale, numberingSystem, outputCalendar: calendar };
    }
    // TRANSFORM
    /**
     * "Set" the DateTime's zone to UTC. Returns a newly-constructed DateTime.
     *
     * Equivalent to {@link DateTime#setZone}('utc')
     * @param {number} [offset=0] - optionally, an offset from UTC in minutes
     * @param {Object} [opts={}] - options to pass to `setZone()`
     * @return {DateTime}
     */
    toUTC(offset2 = 0, opts = {}) {
      return this.setZone(FixedOffsetZone.instance(offset2), opts);
    }
    /**
     * "Set" the DateTime's zone to the host's local zone. Returns a newly-constructed DateTime.
     *
     * Equivalent to `setZone('local')`
     * @return {DateTime}
     */
    toLocal() {
      return this.setZone(Settings.defaultZone);
    }
    /**
     * "Set" the DateTime's zone to specified zone. Returns a newly-constructed DateTime.
     *
     * By default, the setter keeps the underlying time the same (as in, the same timestamp), but the new instance will report different local times and consider DSTs when making computations, as with {@link DateTime#plus}. You may wish to use {@link DateTime#toLocal} and {@link DateTime#toUTC} which provide simple convenience wrappers for commonly used zones.
     * @param {string|Zone} [zone='local'] - a zone identifier. As a string, that can be any IANA zone supported by the host environment, or a fixed-offset name of the form 'UTC+3', or the strings 'local' or 'utc'. You may also supply an instance of a {@link DateTime#Zone} class.
     * @param {Object} opts - options
     * @param {boolean} [opts.keepLocalTime=false] - If true, adjust the underlying time so that the local time stays the same, but in the target zone. You should rarely need this.
     * @return {DateTime}
     */
    setZone(zone, { keepLocalTime = !1, keepCalendarTime = !1 } = {}) {
      if (zone = normalizeZone(zone, Settings.defaultZone), zone.equals(this.zone))
        return this;
      if (zone.isValid) {
        let newTS = this.ts;
        if (keepLocalTime || keepCalendarTime) {
          let offsetGuess = zone.offset(this.ts), asObj = this.toObject();
          [newTS] = objToTS(asObj, offsetGuess, zone);
        }
        return clone(this, { ts: newTS, zone });
      } else
        return _DateTime.invalid(unsupportedZone(zone));
    }
    /**
     * "Set" the locale, numberingSystem, or outputCalendar. Returns a newly-constructed DateTime.
     * @param {Object} properties - the properties to set
     * @example DateTime.local(2017, 5, 25).reconfigure({ locale: 'en-GB' })
     * @return {DateTime}
     */
    reconfigure({ locale, numberingSystem, outputCalendar } = {}) {
      let loc = this.loc.clone({ locale, numberingSystem, outputCalendar });
      return clone(this, { loc });
    }
    /**
     * "Set" the locale. Returns a newly-constructed DateTime.
     * Just a convenient alias for reconfigure({ locale })
     * @example DateTime.local(2017, 5, 25).setLocale('en-GB')
     * @return {DateTime}
     */
    setLocale(locale) {
      return this.reconfigure({ locale });
    }
    /**
     * "Set" the values of specified units. Returns a newly-constructed DateTime.
     * You can only set units with this method; for "setting" metadata, see {@link DateTime#reconfigure} and {@link DateTime#setZone}.
     *
     * This method also supports setting locale-based week units, i.e. `localWeekday`, `localWeekNumber` and `localWeekYear`.
     * They cannot be mixed with ISO-week units like `weekday`.
     * @param {Object} values - a mapping of units to numbers
     * @example dt.set({ year: 2017 })
     * @example dt.set({ hour: 8, minute: 30 })
     * @example dt.set({ weekday: 5 })
     * @example dt.set({ year: 2005, ordinal: 234 })
     * @return {DateTime}
     */
    set(values) {
      if (!this.isValid) return this;
      let normalized = normalizeObject(values, normalizeUnitWithLocalWeeks), { minDaysInFirstWeek, startOfWeek } = usesLocalWeekValues(normalized, this.loc), settingWeekStuff = !isUndefined(normalized.weekYear) || !isUndefined(normalized.weekNumber) || !isUndefined(normalized.weekday), containsOrdinal = !isUndefined(normalized.ordinal), containsGregorYear = !isUndefined(normalized.year), containsGregorMD = !isUndefined(normalized.month) || !isUndefined(normalized.day), containsGregor = containsGregorYear || containsGregorMD, definiteWeekDef = normalized.weekYear || normalized.weekNumber;
      if ((containsGregor || containsOrdinal) && definiteWeekDef)
        throw new ConflictingSpecificationError(
          "Can't mix weekYear/weekNumber units with year/month/day or ordinals"
        );
      if (containsGregorMD && containsOrdinal)
        throw new ConflictingSpecificationError("Can't mix ordinal dates with month/day");
      let mixed;
      settingWeekStuff ? mixed = weekToGregorian(
        { ...gregorianToWeek(this.c, minDaysInFirstWeek, startOfWeek), ...normalized },
        minDaysInFirstWeek,
        startOfWeek
      ) : isUndefined(normalized.ordinal) ? (mixed = { ...this.toObject(), ...normalized }, isUndefined(normalized.day) && (mixed.day = Math.min(daysInMonth(mixed.year, mixed.month), mixed.day))) : mixed = ordinalToGregorian({ ...gregorianToOrdinal(this.c), ...normalized });
      let [ts, o] = objToTS(mixed, this.o, this.zone);
      return clone(this, { ts, o });
    }
    /**
     * Add a period of time to this DateTime and return the resulting DateTime
     *
     * Adding hours, minutes, seconds, or milliseconds increases the timestamp by the right number of milliseconds. Adding days, months, or years shifts the calendar, accounting for DSTs and leap years along the way. Thus, `dt.plus({ hours: 24 })` may result in a different time than `dt.plus({ days: 1 })` if there's a DST shift in between.
     * @param {Duration|Object|number} duration - The amount to add. Either a Luxon Duration, a number of milliseconds, the object argument to Duration.fromObject()
     * @example DateTime.now().plus(123) //~> in 123 milliseconds
     * @example DateTime.now().plus({ minutes: 15 }) //~> in 15 minutes
     * @example DateTime.now().plus({ days: 1 }) //~> this time tomorrow
     * @example DateTime.now().plus({ days: -1 }) //~> this time yesterday
     * @example DateTime.now().plus({ hours: 3, minutes: 13 }) //~> in 3 hr, 13 min
     * @example DateTime.now().plus(Duration.fromObject({ hours: 3, minutes: 13 })) //~> in 3 hr, 13 min
     * @return {DateTime}
     */
    plus(duration) {
      if (!this.isValid) return this;
      let dur = Duration.fromDurationLike(duration);
      return clone(this, adjustTime(this, dur));
    }
    /**
     * Subtract a period of time to this DateTime and return the resulting DateTime
     * See {@link DateTime#plus}
     * @param {Duration|Object|number} duration - The amount to subtract. Either a Luxon Duration, a number of milliseconds, the object argument to Duration.fromObject()
     @return {DateTime}
     */
    minus(duration) {
      if (!this.isValid) return this;
      let dur = Duration.fromDurationLike(duration).negate();
      return clone(this, adjustTime(this, dur));
    }
    /**
     * "Set" this DateTime to the beginning of a unit of time.
     * @param {string} unit - The unit to go to the beginning of. Can be 'year', 'quarter', 'month', 'week', 'day', 'hour', 'minute', 'second', or 'millisecond'.
     * @param {Object} opts - options
     * @param {boolean} [opts.useLocaleWeeks=false] - If true, use weeks based on the locale, i.e. use the locale-dependent start of the week
     * @example DateTime.local(2014, 3, 3).startOf('month').toISODate(); //=> '2014-03-01'
     * @example DateTime.local(2014, 3, 3).startOf('year').toISODate(); //=> '2014-01-01'
     * @example DateTime.local(2014, 3, 3).startOf('week').toISODate(); //=> '2014-03-03', weeks always start on Mondays
     * @example DateTime.local(2014, 3, 3, 5, 30).startOf('day').toISOTime(); //=> '00:00.000-05:00'
     * @example DateTime.local(2014, 3, 3, 5, 30).startOf('hour').toISOTime(); //=> '05:00:00.000-05:00'
     * @return {DateTime}
     */
    startOf(unit, { useLocaleWeeks = !1 } = {}) {
      if (!this.isValid) return this;
      let o = {}, normalizedUnit = Duration.normalizeUnit(unit);
      switch (normalizedUnit) {
        case "years":
          o.month = 1;
        // falls through
        case "quarters":
        case "months":
          o.day = 1;
        // falls through
        case "weeks":
        case "days":
          o.hour = 0;
        // falls through
        case "hours":
          o.minute = 0;
        // falls through
        case "minutes":
          o.second = 0;
        // falls through
        case "seconds":
          o.millisecond = 0;
          break;
      }
      if (normalizedUnit === "weeks")
        if (useLocaleWeeks) {
          let startOfWeek = this.loc.getStartOfWeek(), { weekday } = this;
          weekday < startOfWeek && (o.weekNumber = this.weekNumber - 1), o.weekday = startOfWeek;
        } else
          o.weekday = 1;
      if (normalizedUnit === "quarters") {
        let q = Math.ceil(this.month / 3);
        o.month = (q - 1) * 3 + 1;
      }
      return this.set(o);
    }
    /**
     * "Set" this DateTime to the end (meaning the last millisecond) of a unit of time
     * @param {string} unit - The unit to go to the end of. Can be 'year', 'quarter', 'month', 'week', 'day', 'hour', 'minute', 'second', or 'millisecond'.
     * @param {Object} opts - options
     * @param {boolean} [opts.useLocaleWeeks=false] - If true, use weeks based on the locale, i.e. use the locale-dependent start of the week
     * @example DateTime.local(2014, 3, 3).endOf('month').toISO(); //=> '2014-03-31T23:59:59.999-05:00'
     * @example DateTime.local(2014, 3, 3).endOf('year').toISO(); //=> '2014-12-31T23:59:59.999-05:00'
     * @example DateTime.local(2014, 3, 3).endOf('week').toISO(); // => '2014-03-09T23:59:59.999-05:00', weeks start on Mondays
     * @example DateTime.local(2014, 3, 3, 5, 30).endOf('day').toISO(); //=> '2014-03-03T23:59:59.999-05:00'
     * @example DateTime.local(2014, 3, 3, 5, 30).endOf('hour').toISO(); //=> '2014-03-03T05:59:59.999-05:00'
     * @return {DateTime}
     */
    endOf(unit, opts) {
      return this.isValid ? this.plus({ [unit]: 1 }).startOf(unit, opts).minus(1) : this;
    }
    // OUTPUT
    /**
     * Returns a string representation of this DateTime formatted according to the specified format string.
     * **You may not want this.** See {@link DateTime#toLocaleString} for a more flexible formatting tool. For a table of tokens and their interpretations, see [here](https://moment.github.io/luxon/#/formatting?id=table-of-tokens).
     * Defaults to en-US if no locale has been specified, regardless of the system's locale.
     * @param {string} fmt - the format string
     * @param {Object} opts - opts to override the configuration options on this DateTime
     * @example DateTime.now().toFormat('yyyy LLL dd') //=> '2017 Apr 22'
     * @example DateTime.now().setLocale('fr').toFormat('yyyy LLL dd') //=> '2017 avr. 22'
     * @example DateTime.now().toFormat('yyyy LLL dd', { locale: "fr" }) //=> '2017 avr. 22'
     * @example DateTime.now().toFormat("HH 'hours and' mm 'minutes'") //=> '20 hours and 55 minutes'
     * @return {string}
     */
    toFormat(fmt, opts = {}) {
      return this.isValid ? Formatter.create(this.loc.redefaultToEN(opts)).formatDateTimeFromString(this, fmt) : INVALID;
    }
    /**
     * Returns a localized string representing this date. Accepts the same options as the Intl.DateTimeFormat constructor and any presets defined by Luxon, such as `DateTime.DATE_FULL` or `DateTime.TIME_SIMPLE`.
     * The exact behavior of this method is browser-specific, but in general it will return an appropriate representation
     * of the DateTime in the assigned locale.
     * Defaults to the system's locale if no locale has been specified
     * @see https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/DateTimeFormat
     * @param formatOpts {Object} - Intl.DateTimeFormat constructor options and configuration options
     * @param {Object} opts - opts to override the configuration options on this DateTime
     * @example DateTime.now().toLocaleString(); //=> 4/20/2017
     * @example DateTime.now().setLocale('en-gb').toLocaleString(); //=> '20/04/2017'
     * @example DateTime.now().toLocaleString(DateTime.DATE_FULL); //=> 'April 20, 2017'
     * @example DateTime.now().toLocaleString(DateTime.DATE_FULL, { locale: 'fr' }); //=> '28 août 2022'
     * @example DateTime.now().toLocaleString(DateTime.TIME_SIMPLE); //=> '11:32 AM'
     * @example DateTime.now().toLocaleString(DateTime.DATETIME_SHORT); //=> '4/20/2017, 11:32 AM'
     * @example DateTime.now().toLocaleString({ weekday: 'long', month: 'long', day: '2-digit' }); //=> 'Thursday, April 20'
     * @example DateTime.now().toLocaleString({ weekday: 'short', month: 'short', day: '2-digit', hour: '2-digit', minute: '2-digit' }); //=> 'Thu, Apr 20, 11:27 AM'
     * @example DateTime.now().toLocaleString({ hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }); //=> '11:32'
     * @return {string}
     */
    toLocaleString(formatOpts = DATE_SHORT, opts = {}) {
      return this.isValid ? Formatter.create(this.loc.clone(opts), formatOpts).formatDateTime(this) : INVALID;
    }
    /**
     * Returns an array of format "parts", meaning individual tokens along with metadata. This is allows callers to post-process individual sections of the formatted output.
     * Defaults to the system's locale if no locale has been specified
     * @see https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/DateTimeFormat/formatToParts
     * @param opts {Object} - Intl.DateTimeFormat constructor options, same as `toLocaleString`.
     * @example DateTime.now().toLocaleParts(); //=> [
     *                                   //=>   { type: 'day', value: '25' },
     *                                   //=>   { type: 'literal', value: '/' },
     *                                   //=>   { type: 'month', value: '05' },
     *                                   //=>   { type: 'literal', value: '/' },
     *                                   //=>   { type: 'year', value: '1982' }
     *                                   //=> ]
     */
    toLocaleParts(opts = {}) {
      return this.isValid ? Formatter.create(this.loc.clone(opts), opts).formatDateTimeParts(this) : [];
    }
    /**
     * Returns an ISO 8601-compliant string representation of this DateTime
     * @param {Object} opts - options
     * @param {boolean} [opts.suppressMilliseconds=false] - exclude milliseconds from the format if they're 0
     * @param {boolean} [opts.suppressSeconds=false] - exclude seconds from the format if they're 0
     * @param {boolean} [opts.includeOffset=true] - include the offset, such as 'Z' or '-04:00'
     * @param {boolean} [opts.extendedZone=false] - add the time zone format extension
     * @param {string} [opts.format='extended'] - choose between the basic and extended format
     * @param {string} [opts.precision='milliseconds'] - truncate output to desired presicion: 'years', 'months', 'days', 'hours', 'minutes', 'seconds' or 'milliseconds'. When precision and suppressSeconds or suppressMilliseconds are used together, precision sets the maximum unit shown in the output, however seconds or milliseconds will still be suppressed if they are 0.
     * @example DateTime.utc(1983, 5, 25).toISO() //=> '1982-05-25T00:00:00.000Z'
     * @example DateTime.now().toISO() //=> '2017-04-22T20:47:05.335-04:00'
     * @example DateTime.now().toISO({ includeOffset: false }) //=> '2017-04-22T20:47:05.335'
     * @example DateTime.now().toISO({ format: 'basic' }) //=> '20170422T204705.335-0400'
     * @example DateTime.now().toISO({ precision: 'day' }) //=> '2017-04-22Z'
     * @example DateTime.now().toISO({ precision: 'minute' }) //=> '2017-04-22T20:47Z'
     * @return {string|null}
     */
    toISO({
      format = "extended",
      suppressSeconds = !1,
      suppressMilliseconds = !1,
      includeOffset = !0,
      extendedZone = !1,
      precision = "milliseconds"
    } = {}) {
      if (!this.isValid)
        return null;
      precision = normalizeUnit(precision);
      let ext = format === "extended", c = toISODate(this, ext, precision);
      return orderedUnits.indexOf(precision) >= 3 && (c += "T"), c += toISOTime(
        this,
        ext,
        suppressSeconds,
        suppressMilliseconds,
        includeOffset,
        extendedZone,
        precision
      ), c;
    }
    /**
     * Returns an ISO 8601-compliant string representation of this DateTime's date component
     * @param {Object} opts - options
     * @param {string} [opts.format='extended'] - choose between the basic and extended format
     * @param {string} [opts.precision='day'] - truncate output to desired precision: 'years', 'months', or 'days'.
     * @example DateTime.utc(1982, 5, 25).toISODate() //=> '1982-05-25'
     * @example DateTime.utc(1982, 5, 25).toISODate({ format: 'basic' }) //=> '19820525'
     * @example DateTime.utc(1982, 5, 25).toISODate({ precision: 'month' }) //=> '1982-05'
     * @return {string|null}
     */
    toISODate({ format = "extended", precision = "day" } = {}) {
      return this.isValid ? toISODate(this, format === "extended", normalizeUnit(precision)) : null;
    }
    /**
     * Returns an ISO 8601-compliant string representation of this DateTime's week date
     * @example DateTime.utc(1982, 5, 25).toISOWeekDate() //=> '1982-W21-2'
     * @return {string}
     */
    toISOWeekDate() {
      return toTechFormat(this, "kkkk-'W'WW-c");
    }
    /**
     * Returns an ISO 8601-compliant string representation of this DateTime's time component
     * @param {Object} opts - options
     * @param {boolean} [opts.suppressMilliseconds=false] - exclude milliseconds from the format if they're 0
     * @param {boolean} [opts.suppressSeconds=false] - exclude seconds from the format if they're 0
     * @param {boolean} [opts.includeOffset=true] - include the offset, such as 'Z' or '-04:00'
     * @param {boolean} [opts.extendedZone=true] - add the time zone format extension
     * @param {boolean} [opts.includePrefix=false] - include the `T` prefix
     * @param {string} [opts.format='extended'] - choose between the basic and extended format
     * @param {string} [opts.precision='milliseconds'] - truncate output to desired presicion: 'hours', 'minutes', 'seconds' or 'milliseconds'. When precision and suppressSeconds or suppressMilliseconds are used together, precision sets the maximum unit shown in the output, however seconds or milliseconds will still be suppressed if they are 0.
     * @example DateTime.utc().set({ hour: 7, minute: 34 }).toISOTime() //=> '07:34:19.361Z'
     * @example DateTime.utc().set({ hour: 7, minute: 34, seconds: 0, milliseconds: 0 }).toISOTime({ suppressSeconds: true }) //=> '07:34Z'
     * @example DateTime.utc().set({ hour: 7, minute: 34 }).toISOTime({ format: 'basic' }) //=> '073419.361Z'
     * @example DateTime.utc().set({ hour: 7, minute: 34 }).toISOTime({ includePrefix: true }) //=> 'T07:34:19.361Z'
     * @example DateTime.utc().set({ hour: 7, minute: 34, second: 56 }).toISOTime({ precision: 'minute' }) //=> '07:34Z'
     * @return {string}
     */
    toISOTime({
      suppressMilliseconds = !1,
      suppressSeconds = !1,
      includeOffset = !0,
      includePrefix = !1,
      extendedZone = !1,
      format = "extended",
      precision = "milliseconds"
    } = {}) {
      return this.isValid ? (precision = normalizeUnit(precision), (includePrefix && orderedUnits.indexOf(precision) >= 3 ? "T" : "") + toISOTime(
        this,
        format === "extended",
        suppressSeconds,
        suppressMilliseconds,
        includeOffset,
        extendedZone,
        precision
      )) : null;
    }
    /**
     * Returns an RFC 2822-compatible string representation of this DateTime
     * @example DateTime.utc(2014, 7, 13).toRFC2822() //=> 'Sun, 13 Jul 2014 00:00:00 +0000'
     * @example DateTime.local(2014, 7, 13).toRFC2822() //=> 'Sun, 13 Jul 2014 00:00:00 -0400'
     * @return {string}
     */
    toRFC2822() {
      return toTechFormat(this, "EEE, dd LLL yyyy HH:mm:ss ZZZ", !1);
    }
    /**
     * Returns a string representation of this DateTime appropriate for use in HTTP headers. The output is always expressed in GMT.
     * Specifically, the string conforms to RFC 1123.
     * @see https://www.w3.org/Protocols/rfc2616/rfc2616-sec3.html#sec3.3.1
     * @example DateTime.utc(2014, 7, 13).toHTTP() //=> 'Sun, 13 Jul 2014 00:00:00 GMT'
     * @example DateTime.utc(2014, 7, 13, 19).toHTTP() //=> 'Sun, 13 Jul 2014 19:00:00 GMT'
     * @return {string}
     */
    toHTTP() {
      return toTechFormat(this.toUTC(), "EEE, dd LLL yyyy HH:mm:ss 'GMT'");
    }
    /**
     * Returns a string representation of this DateTime appropriate for use in SQL Date
     * @example DateTime.utc(2014, 7, 13).toSQLDate() //=> '2014-07-13'
     * @return {string|null}
     */
    toSQLDate() {
      return this.isValid ? toISODate(this, !0) : null;
    }
    /**
     * Returns a string representation of this DateTime appropriate for use in SQL Time
     * @param {Object} opts - options
     * @param {boolean} [opts.includeZone=false] - include the zone, such as 'America/New_York'. Overrides includeOffset.
     * @param {boolean} [opts.includeOffset=true] - include the offset, such as 'Z' or '-04:00'
     * @param {boolean} [opts.includeOffsetSpace=true] - include the space between the time and the offset, such as '05:15:16.345 -04:00'
     * @example DateTime.utc().toSQL() //=> '05:15:16.345'
     * @example DateTime.now().toSQL() //=> '05:15:16.345 -04:00'
     * @example DateTime.now().toSQL({ includeOffset: false }) //=> '05:15:16.345'
     * @example DateTime.now().toSQL({ includeZone: false }) //=> '05:15:16.345 America/New_York'
     * @return {string}
     */
    toSQLTime({ includeOffset = !0, includeZone = !1, includeOffsetSpace = !0 } = {}) {
      let fmt = "HH:mm:ss.SSS";
      return (includeZone || includeOffset) && (includeOffsetSpace && (fmt += " "), includeZone ? fmt += "z" : includeOffset && (fmt += "ZZ")), toTechFormat(this, fmt, !0);
    }
    /**
     * Returns a string representation of this DateTime appropriate for use in SQL DateTime
     * @param {Object} opts - options
     * @param {boolean} [opts.includeZone=false] - include the zone, such as 'America/New_York'. Overrides includeOffset.
     * @param {boolean} [opts.includeOffset=true] - include the offset, such as 'Z' or '-04:00'
     * @param {boolean} [opts.includeOffsetSpace=true] - include the space between the time and the offset, such as '05:15:16.345 -04:00'
     * @example DateTime.utc(2014, 7, 13).toSQL() //=> '2014-07-13 00:00:00.000 Z'
     * @example DateTime.local(2014, 7, 13).toSQL() //=> '2014-07-13 00:00:00.000 -04:00'
     * @example DateTime.local(2014, 7, 13).toSQL({ includeOffset: false }) //=> '2014-07-13 00:00:00.000'
     * @example DateTime.local(2014, 7, 13).toSQL({ includeZone: true }) //=> '2014-07-13 00:00:00.000 America/New_York'
     * @return {string}
     */
    toSQL(opts = {}) {
      return this.isValid ? `${this.toSQLDate()} ${this.toSQLTime(opts)}` : null;
    }
    /**
     * Returns a string representation of this DateTime appropriate for debugging
     * @return {string}
     */
    toString() {
      return this.isValid ? this.toISO() : INVALID;
    }
    /**
     * Returns a string representation of this DateTime appropriate for the REPL.
     * @return {string}
     */
    [/* @__PURE__ */ Symbol.for("nodejs.util.inspect.custom")]() {
      return this.isValid ? `DateTime { ts: ${this.toISO()}, zone: ${this.zone.name}, locale: ${this.locale} }` : `DateTime { Invalid, reason: ${this.invalidReason} }`;
    }
    /**
     * Returns the epoch milliseconds of this DateTime. Alias of {@link DateTime#toMillis}
     * @return {number}
     */
    valueOf() {
      return this.toMillis();
    }
    /**
     * Returns the epoch milliseconds of this DateTime.
     * @return {number}
     */
    toMillis() {
      return this.isValid ? this.ts : NaN;
    }
    /**
     * Returns the epoch seconds (including milliseconds in the fractional part) of this DateTime.
     * @return {number}
     */
    toSeconds() {
      return this.isValid ? this.ts / 1e3 : NaN;
    }
    /**
     * Returns the epoch seconds (as a whole number) of this DateTime.
     * @return {number}
     */
    toUnixInteger() {
      return this.isValid ? Math.floor(this.ts / 1e3) : NaN;
    }
    /**
     * Returns an ISO 8601 representation of this DateTime appropriate for use in JSON.
     * @return {string}
     */
    toJSON() {
      return this.toISO();
    }
    /**
     * Returns a BSON serializable equivalent to this DateTime.
     * @return {Date}
     */
    toBSON() {
      return this.toJSDate();
    }
    /**
     * Returns a JavaScript object with this DateTime's year, month, day, and so on.
     * @param opts - options for generating the object
     * @param {boolean} [opts.includeConfig=false] - include configuration attributes in the output
     * @example DateTime.now().toObject() //=> { year: 2017, month: 4, day: 22, hour: 20, minute: 49, second: 42, millisecond: 268 }
     * @return {Object}
     */
    toObject(opts = {}) {
      if (!this.isValid) return {};
      let base = { ...this.c };
      return opts.includeConfig && (base.outputCalendar = this.outputCalendar, base.numberingSystem = this.loc.numberingSystem, base.locale = this.loc.locale), base;
    }
    /**
     * Returns a JavaScript Date equivalent to this DateTime.
     * @return {Date}
     */
    toJSDate() {
      return new Date(this.isValid ? this.ts : NaN);
    }
    // COMPARE
    /**
     * Return the difference between two DateTimes as a Duration.
     * @param {DateTime} otherDateTime - the DateTime to compare this one to
     * @param {string|string[]} [unit=['milliseconds']] - the unit or array of units (such as 'hours' or 'days') to include in the duration.
     * @param {Object} opts - options that affect the creation of the Duration
     * @param {string} [opts.conversionAccuracy='casual'] - the conversion system to use
     * @example
     * var i1 = DateTime.fromISO('1982-05-25T09:45'),
     *     i2 = DateTime.fromISO('1983-10-14T10:30');
     * i2.diff(i1).toObject() //=> { milliseconds: 43807500000 }
     * i2.diff(i1, 'hours').toObject() //=> { hours: 12168.75 }
     * i2.diff(i1, ['months', 'days']).toObject() //=> { months: 16, days: 19.03125 }
     * i2.diff(i1, ['months', 'days', 'hours']).toObject() //=> { months: 16, days: 19, hours: 0.75 }
     * @return {Duration}
     */
    diff(otherDateTime, unit = "milliseconds", opts = {}) {
      if (!this.isValid || !otherDateTime.isValid)
        return Duration.invalid("created by diffing an invalid DateTime");
      let durOpts = { locale: this.locale, numberingSystem: this.numberingSystem, ...opts }, units = maybeArray(unit).map(Duration.normalizeUnit), otherIsLater = otherDateTime.valueOf() > this.valueOf(), earlier = otherIsLater ? this : otherDateTime, later = otherIsLater ? otherDateTime : this, diffed = diff(earlier, later, units, durOpts);
      return otherIsLater ? diffed.negate() : diffed;
    }
    /**
     * Return the difference between this DateTime and right now.
     * See {@link DateTime#diff}
     * @param {string|string[]} [unit=['milliseconds']] - the unit or units units (such as 'hours' or 'days') to include in the duration
     * @param {Object} opts - options that affect the creation of the Duration
     * @param {string} [opts.conversionAccuracy='casual'] - the conversion system to use
     * @return {Duration}
     */
    diffNow(unit = "milliseconds", opts = {}) {
      return this.diff(_DateTime.now(), unit, opts);
    }
    /**
     * Return an Interval spanning between this DateTime and another DateTime
     * @param {DateTime} otherDateTime - the other end point of the Interval
     * @return {Interval|DateTime}
     */
    until(otherDateTime) {
      return this.isValid ? Interval.fromDateTimes(this, otherDateTime) : this;
    }
    /**
     * Return whether this DateTime is in the same unit of time as another DateTime.
     * Higher-order units must also be identical for this function to return `true`.
     * Note that time zones are **ignored** in this comparison, which compares the **local** calendar time. Use {@link DateTime#setZone} to convert one of the dates if needed.
     * @param {DateTime} otherDateTime - the other DateTime
     * @param {string} unit - the unit of time to check sameness on
     * @param {Object} opts - options
     * @param {boolean} [opts.useLocaleWeeks=false] - If true, use weeks based on the locale, i.e. use the locale-dependent start of the week; only the locale of this DateTime is used
     * @example DateTime.now().hasSame(otherDT, 'day'); //~> true if otherDT is in the same current calendar day
     * @return {boolean}
     */
    hasSame(otherDateTime, unit, opts) {
      if (!this.isValid) return !1;
      let inputMs = otherDateTime.valueOf(), adjustedToZone = this.setZone(otherDateTime.zone, { keepLocalTime: !0 });
      return adjustedToZone.startOf(unit, opts) <= inputMs && inputMs <= adjustedToZone.endOf(unit, opts);
    }
    /**
     * Equality check
     * Two DateTimes are equal if and only if they represent the same millisecond, have the same zone and location, and are both valid.
     * To compare just the millisecond values, use `+dt1 === +dt2`.
     * @param {DateTime} other - the other DateTime
     * @return {boolean}
     */
    equals(other) {
      return this.isValid && other.isValid && this.valueOf() === other.valueOf() && this.zone.equals(other.zone) && this.loc.equals(other.loc);
    }
    /**
     * Returns a string representation of a this time relative to now, such as "in two days". Can only internationalize if your
     * platform supports Intl.RelativeTimeFormat. Rounds towards zero by default.
     * @param {Object} options - options that affect the output
     * @param {DateTime} [options.base=DateTime.now()] - the DateTime to use as the basis to which this time is compared. Defaults to now.
     * @param {string} [options.style="long"] - the style of units, must be "long", "short", or "narrow"
     * @param {string|string[]} options.unit - use a specific unit or array of units; if omitted, or an array, the method will pick the best unit. Use an array or one of "years", "quarters", "months", "weeks", "days", "hours", "minutes", or "seconds"
     * @param {boolean} [options.round=true] - whether to round the numbers in the output.
     * @param {string} [options.rounding="trunc"] - rounding method to use when rounding the numbers in the output. Can be "trunc" (toward zero), "expand" (away from zero), "round", "floor", or "ceil".
     * @param {number} [options.padding=0] - padding in milliseconds. This allows you to round up the result if it fits inside the threshold. Don't use in combination with {round: false} because the decimal output will include the padding.
     * @param {string} options.locale - override the locale of this DateTime
     * @param {string} options.numberingSystem - override the numberingSystem of this DateTime. The Intl system may choose not to honor this
     * @example DateTime.now().plus({ days: 1 }).toRelative() //=> "in 1 day"
     * @example DateTime.now().setLocale("es").toRelative({ days: 1 }) //=> "dentro de 1 día"
     * @example DateTime.now().plus({ days: 1 }).toRelative({ locale: "fr" }) //=> "dans 23 heures"
     * @example DateTime.now().minus({ days: 2 }).toRelative() //=> "2 days ago"
     * @example DateTime.now().minus({ days: 2 }).toRelative({ unit: "hours" }) //=> "48 hours ago"
     * @example DateTime.now().minus({ hours: 36 }).toRelative({ round: false }) //=> "1.5 days ago"
     */
    toRelative(options = {}) {
      if (!this.isValid) return null;
      let base = options.base || _DateTime.fromObject({}, { zone: this.zone }), padding = options.padding ? this < base ? -options.padding : options.padding : 0, units = ["years", "months", "days", "hours", "minutes", "seconds"], unit = options.unit;
      return Array.isArray(options.unit) && (units = options.unit, unit = void 0), diffRelative(base, this.plus(padding), {
        ...options,
        numeric: "always",
        units,
        unit
      });
    }
    /**
     * Returns a string representation of this date relative to today, such as "yesterday" or "next month".
     * Only internationalizes on platforms that supports Intl.RelativeTimeFormat.
     * @param {Object} options - options that affect the output
     * @param {DateTime} [options.base=DateTime.now()] - the DateTime to use as the basis to which this time is compared. Defaults to now.
     * @param {string} options.locale - override the locale of this DateTime
     * @param {string} options.unit - use a specific unit; if omitted, the method will pick the unit. Use one of "years", "quarters", "months", "weeks", or "days"
     * @param {string} options.numberingSystem - override the numberingSystem of this DateTime. The Intl system may choose not to honor this
     * @example DateTime.now().plus({ days: 1 }).toRelativeCalendar() //=> "tomorrow"
     * @example DateTime.now().setLocale("es").plus({ days: 1 }).toRelative() //=> ""mañana"
     * @example DateTime.now().plus({ days: 1 }).toRelativeCalendar({ locale: "fr" }) //=> "demain"
     * @example DateTime.now().minus({ days: 2 }).toRelativeCalendar() //=> "2 days ago"
     */
    toRelativeCalendar(options = {}) {
      return this.isValid ? diffRelative(options.base || _DateTime.fromObject({}, { zone: this.zone }), this, {
        ...options,
        numeric: "auto",
        units: ["years", "months", "days"],
        calendary: !0
      }) : null;
    }
    /**
     * Return the min of several date times
     * @param {...DateTime} dateTimes - the DateTimes from which to choose the minimum
     * @return {DateTime} the min DateTime, or undefined if called with no argument
     */
    static min(...dateTimes) {
      if (!dateTimes.every(_DateTime.isDateTime))
        throw new InvalidArgumentError("min requires all arguments be DateTimes");
      return bestBy(dateTimes, (i) => i.valueOf(), Math.min);
    }
    /**
     * Return the max of several date times
     * @param {...DateTime} dateTimes - the DateTimes from which to choose the maximum
     * @return {DateTime} the max DateTime, or undefined if called with no argument
     */
    static max(...dateTimes) {
      if (!dateTimes.every(_DateTime.isDateTime))
        throw new InvalidArgumentError("max requires all arguments be DateTimes");
      return bestBy(dateTimes, (i) => i.valueOf(), Math.max);
    }
    // MISC
    /**
     * Explain how a string would be parsed by fromFormat()
     * @param {string} text - the string to parse
     * @param {string} fmt - the format the string is expected to be in (see description)
     * @param {Object} options - options taken by fromFormat()
     * @return {Object}
     */
    static fromFormatExplain(text, fmt, options = {}) {
      let { locale = null, numberingSystem = null } = options, localeToUse = Locale.fromOpts({
        locale,
        numberingSystem,
        defaultToEN: !0
      });
      return explainFromTokens(localeToUse, text, fmt);
    }
    /**
     * @deprecated use fromFormatExplain instead
     */
    static fromStringExplain(text, fmt, options = {}) {
      return _DateTime.fromFormatExplain(text, fmt, options);
    }
    /**
     * Build a parser for `fmt` using the given locale. This parser can be passed
     * to {@link DateTime.fromFormatParser} to a parse a date in this format. This
     * can be used to optimize cases where many dates need to be parsed in a
     * specific format.
     *
     * @param {String} fmt - the format the string is expected to be in (see
     * description)
     * @param {Object} options - options used to set locale and numberingSystem
     * for parser
     * @returns {TokenParser} - opaque object to be used
     */
    static buildFormatParser(fmt, options = {}) {
      let { locale = null, numberingSystem = null } = options, localeToUse = Locale.fromOpts({
        locale,
        numberingSystem,
        defaultToEN: !0
      });
      return new TokenParser(localeToUse, fmt);
    }
    /**
     * Create a DateTime from an input string and format parser.
     *
     * The format parser must have been created with the same locale as this call.
     *
     * @param {String} text - the string to parse
     * @param {TokenParser} formatParser - parser from {@link DateTime.buildFormatParser}
     * @param {Object} opts - options taken by fromFormat()
     * @returns {DateTime}
     */
    static fromFormatParser(text, formatParser, opts = {}) {
      if (isUndefined(text) || isUndefined(formatParser))
        throw new InvalidArgumentError(
          "fromFormatParser requires an input string and a format parser"
        );
      let { locale = null, numberingSystem = null } = opts, localeToUse = Locale.fromOpts({
        locale,
        numberingSystem,
        defaultToEN: !0
      });
      if (!localeToUse.equals(formatParser.locale))
        throw new InvalidArgumentError(
          `fromFormatParser called with a locale of ${localeToUse}, but the format parser was created for ${formatParser.locale}`
        );
      let { result, zone, specificOffset, invalidReason } = formatParser.explainFromTokens(text);
      return invalidReason ? _DateTime.invalid(invalidReason) : parseDataToDateTime(
        result,
        zone,
        opts,
        `format ${formatParser.format}`,
        text,
        specificOffset
      );
    }
    // FORMAT PRESETS
    /**
     * {@link DateTime#toLocaleString} format like 10/14/1983
     * @type {Object}
     */
    static get DATE_SHORT() {
      return DATE_SHORT;
    }
    /**
     * {@link DateTime#toLocaleString} format like 'Oct 14, 1983'
     * @type {Object}
     */
    static get DATE_MED() {
      return DATE_MED;
    }
    /**
     * {@link DateTime#toLocaleString} format like 'Fri, Oct 14, 1983'
     * @type {Object}
     */
    static get DATE_MED_WITH_WEEKDAY() {
      return DATE_MED_WITH_WEEKDAY;
    }
    /**
     * {@link DateTime#toLocaleString} format like 'October 14, 1983'
     * @type {Object}
     */
    static get DATE_FULL() {
      return DATE_FULL;
    }
    /**
     * {@link DateTime#toLocaleString} format like 'Tuesday, October 14, 1983'
     * @type {Object}
     */
    static get DATE_HUGE() {
      return DATE_HUGE;
    }
    /**
     * {@link DateTime#toLocaleString} format like '09:30 AM'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get TIME_SIMPLE() {
      return TIME_SIMPLE;
    }
    /**
     * {@link DateTime#toLocaleString} format like '09:30:23 AM'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get TIME_WITH_SECONDS() {
      return TIME_WITH_SECONDS;
    }
    /**
     * {@link DateTime#toLocaleString} format like '09:30:23 AM EDT'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get TIME_WITH_SHORT_OFFSET() {
      return TIME_WITH_SHORT_OFFSET;
    }
    /**
     * {@link DateTime#toLocaleString} format like '09:30:23 AM Eastern Daylight Time'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get TIME_WITH_LONG_OFFSET() {
      return TIME_WITH_LONG_OFFSET;
    }
    /**
     * {@link DateTime#toLocaleString} format like '09:30', always 24-hour.
     * @type {Object}
     */
    static get TIME_24_SIMPLE() {
      return TIME_24_SIMPLE;
    }
    /**
     * {@link DateTime#toLocaleString} format like '09:30:23', always 24-hour.
     * @type {Object}
     */
    static get TIME_24_WITH_SECONDS() {
      return TIME_24_WITH_SECONDS;
    }
    /**
     * {@link DateTime#toLocaleString} format like '09:30:23 EDT', always 24-hour.
     * @type {Object}
     */
    static get TIME_24_WITH_SHORT_OFFSET() {
      return TIME_24_WITH_SHORT_OFFSET;
    }
    /**
     * {@link DateTime#toLocaleString} format like '09:30:23 Eastern Daylight Time', always 24-hour.
     * @type {Object}
     */
    static get TIME_24_WITH_LONG_OFFSET() {
      return TIME_24_WITH_LONG_OFFSET;
    }
    /**
     * {@link DateTime#toLocaleString} format like '10/14/1983, 9:30 AM'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get DATETIME_SHORT() {
      return DATETIME_SHORT;
    }
    /**
     * {@link DateTime#toLocaleString} format like '10/14/1983, 9:30:33 AM'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get DATETIME_SHORT_WITH_SECONDS() {
      return DATETIME_SHORT_WITH_SECONDS;
    }
    /**
     * {@link DateTime#toLocaleString} format like 'Oct 14, 1983, 9:30 AM'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get DATETIME_MED() {
      return DATETIME_MED;
    }
    /**
     * {@link DateTime#toLocaleString} format like 'Oct 14, 1983, 9:30:33 AM'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get DATETIME_MED_WITH_SECONDS() {
      return DATETIME_MED_WITH_SECONDS;
    }
    /**
     * {@link DateTime#toLocaleString} format like 'Fri, 14 Oct 1983, 9:30 AM'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get DATETIME_MED_WITH_WEEKDAY() {
      return DATETIME_MED_WITH_WEEKDAY;
    }
    /**
     * {@link DateTime#toLocaleString} format like 'October 14, 1983, 9:30 AM EDT'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get DATETIME_FULL() {
      return DATETIME_FULL;
    }
    /**
     * {@link DateTime#toLocaleString} format like 'October 14, 1983, 9:30:33 AM EDT'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get DATETIME_FULL_WITH_SECONDS() {
      return DATETIME_FULL_WITH_SECONDS;
    }
    /**
     * {@link DateTime#toLocaleString} format like 'Friday, October 14, 1983, 9:30 AM Eastern Daylight Time'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get DATETIME_HUGE() {
      return DATETIME_HUGE;
    }
    /**
     * {@link DateTime#toLocaleString} format like 'Friday, October 14, 1983, 9:30:33 AM Eastern Daylight Time'. Only 12-hour if the locale is.
     * @type {Object}
     */
    static get DATETIME_HUGE_WITH_SECONDS() {
      return DATETIME_HUGE_WITH_SECONDS;
    }
  };
  function friendlyDateTime(dateTimeish) {
    if (DateTime.isDateTime(dateTimeish))
      return dateTimeish;
    if (dateTimeish && dateTimeish.valueOf && isNumber(dateTimeish.valueOf()))
      return DateTime.fromJSDate(dateTimeish);
    if (dateTimeish && typeof dateTimeish == "object")
      return DateTime.fromObject(dateTimeish);
    throw new InvalidArgumentError(
      `Unknown datetime argument: ${dateTimeish}, of type ${typeof dateTimeish}`
    );
  }

  // poe1/src/web/price-check/filters/pseudo/utils.ts
  function _findAndResolveByRef(name, modType, itemCategory, hint) {
    let statOrGroup = STAT_BY_REF_V2(name);
    if (!statOrGroup) return;
    let stat2;
    if (!("stats" in statOrGroup))
      stat2 = statOrGroup;
    else {
      let { resolve, stats } = statOrGroup;
      if (resolve.strat === "select" || resolve.strat === "trivial-merge")
        stat2 = _resolveTranslation(statOrGroup, { matchStr: "", itemCategory, modType, roll: void 0 });
      else {
        if (!hint || hint.expected !== resolve.strat) return;
        resolve.strat === "percent-merge" ? stat2 = stats[resolve.kind.indexOf(hint.pick === "percent" ? "percent" : "value")] : resolve.strat === "flag-merge" && (stat2 = stats[resolve.kind.indexOf(hint.pick === "flag" ? "flag" : "value")]);
      }
    }
    if (stat2 && modType in stat2.trade.ids)
      return stat2;
  }
  function findAndResolveByRef(name, modType, itemCategory, hint) {
    let stat2 = _findAndResolveByRef(name, modType, itemCategory, hint);
    if (!stat2)
      throw new Error(`Unexpected stat shape: ${name}`);
    return stat2;
  }
  function statToNotFilter(opts) {
    return {
      tradeId: opts.stat.trade.ids[opts.type],
      statRef: opts.stat.ref,
      text: (opts.stat.matchers.find(
        (matcher) => !!matcher.negate == !!opts.negateString
      ) ?? opts.stat.matchers[0]).string,
      tag: opts.type,
      sources: [],
      disabled: opts.disabled,
      not: !0
    };
  }
  function metaNotFilter(opts) {
    return {
      tradeId: ["item.not_group"],
      statRef: "Not",
      text: "Not",
      tag: "filter-group" /* FilterGroup */,
      sources: [],
      disabled: opts.disabled
    };
  }
  function metaCountOneFilter(opts) {
    return {
      tradeId: ["item.count_one_group"],
      statRef: "Count (1)",
      text: "Count (1)",
      tag: "filter-group" /* FilterGroup */,
      sources: [],
      disabled: opts.disabled
    };
  }

  // poe1/src/web/price-check/filters/util.ts
  function decimalPlaces(value, dp) {
    return typeof dp == "number" ? dp : !dp || Math.abs(value) >= 10 ? 0 : Math.abs(value) < 2.3 ? 2 : 1;
  }
  function roundRoll(value, dp) {
    let rounding = Math.pow(10, decimalPlaces(value, dp));
    return Math.trunc(value * rounding) / rounding;
  }
  function percentRoll(value, p, method, dp = !1) {
    let res = value + Math.abs(value) * p / 100, rounding = Math.pow(10, decimalPlaces(value, dp));
    return method((res + Number.EPSILON) * rounding) / rounding;
  }
  function percentRollDelta(value, delta, p, method, dp = !1) {
    let res = value + delta * p / 100, rounding = Math.pow(10, decimalPlaces(value, dp));
    return method((res + Number.EPSILON) * rounding) / rounding;
  }

  // poe1/src/web/price-check/filters/pseudo/index.ts
  var RESISTANCES_INFO = [
    { ref: stat("+#% to All Resistances"), elements: ["fire", "cold", "lightning"], chaos: !0 },
    { ref: stat("+#% to all Elemental Resistances"), elements: ["fire", "cold", "lightning"] },
    { ref: stat("+#% to Fire Resistance"), elements: ["fire"] },
    { ref: stat("+#% to Cold Resistance"), elements: ["cold"] },
    { ref: stat("+#% to Lightning Resistance"), elements: ["lightning"] },
    { ref: stat("+#% to Fire and Lightning Resistances"), elements: ["fire", "lightning"] },
    { ref: stat("+#% to Fire and Cold Resistances"), elements: ["fire", "cold"] },
    { ref: stat("+#% to Cold and Lightning Resistances"), elements: ["cold", "lightning"] },
    { ref: stat("+#% to Chaos Resistance"), elements: [], chaos: !0 },
    { ref: stat("+#% to Fire and Chaos Resistances"), elements: ["fire"], chaos: !0 },
    { ref: stat("+#% to Cold and Chaos Resistances"), elements: ["cold"], chaos: !0 },
    { ref: stat("+#% to Lightning and Chaos Resistances"), elements: ["lightning"], chaos: !0 }
  ], ATTRIBUTES_INFO = [
    { ref: stat("+# to all Attributes"), attributes: ["str", "dex", "int"] },
    { ref: stat("+# to Strength"), attributes: ["str"] },
    { ref: stat("+# to Dexterity"), attributes: ["dex"] },
    { ref: stat("+# to Intelligence"), attributes: ["int"] },
    { ref: stat("+# to Strength and Intelligence"), attributes: ["str", "int"] },
    { ref: stat("+# to Strength and Dexterity"), attributes: ["str", "dex"] },
    { ref: stat("+# to Dexterity and Intelligence"), attributes: ["dex", "int"] }
  ], PSEUDO_RULES = [
    {
      pseudo: stat("+#% total Elemental Resistance"),
      disabled: !1,
      stats: RESISTANCES_INFO.filter((info) => info.elements.length).map((info) => ({ ref: info.ref, multiplier: info.elements.length, keep: info.chaos }))
    },
    {
      pseudo: stat("+#% total to Fire Resistance"),
      group: "to_x_ele_res",
      stats: RESISTANCES_INFO.filter((info) => info.elements.includes("fire")).map((info) => ({ ref: info.ref, keep: info.elements.length > 1 || info.chaos }))
    },
    {
      pseudo: stat("+#% total to Cold Resistance"),
      group: "to_x_ele_res",
      stats: RESISTANCES_INFO.filter((info) => info.elements.includes("cold")).map((info) => ({ ref: info.ref, keep: info.elements.length > 1 || info.chaos }))
    },
    {
      pseudo: stat("+#% total to Lightning Resistance"),
      group: "to_x_ele_res",
      stats: RESISTANCES_INFO.filter((info) => info.elements.includes("lightning")).map((info) => ({ ref: info.ref, keep: info.elements.length > 1 || info.chaos }))
    },
    {
      pseudo: stat("+#% total to Chaos Resistance"),
      stats: RESISTANCES_INFO.filter((info) => info.chaos === !0).map((info) => ({ ref: info.ref, keep: info.elements.length > 0 })),
      mutate(filter) {
        filter.sources.length === 1 && filter.sources[0].modifier.info.type === "crafted" /* Crafted */ ? filter.hidden = "filters.hide_crafted_chaos" : filter.disabled = !1;
      }
    },
    {
      pseudo: stat("+# total to all Attributes"),
      group: "to_all_attrs",
      stats: [
        { ref: stat("+# to all Attributes") }
        // NOTE: not including other sources from `ATTRIBUTES_INFO`
      ]
    },
    {
      pseudo: stat("+# total to Strength"),
      group: "to_x_attr",
      stats: ATTRIBUTES_INFO.filter((info) => info.attributes.includes("str")).map((info) => ({ ref: info.ref, keep: info.attributes.length > 1 }))
    },
    {
      pseudo: stat("+# total to Dexterity"),
      group: "to_x_attr",
      stats: ATTRIBUTES_INFO.filter((info) => info.attributes.includes("dex")).map((info) => ({ ref: info.ref, keep: info.attributes.length > 1 }))
    },
    {
      pseudo: stat("+# total to Intelligence"),
      group: "to_x_attr",
      stats: ATTRIBUTES_INFO.filter((info) => info.attributes.includes("int")).map((info) => ({ ref: info.ref, keep: info.attributes.length > 1 }))
    },
    {
      pseudo: stat("+# total maximum Life"),
      disabled: !1,
      stats: [
        { ref: stat("+# to maximum Life"), required: !0 },
        ...ATTRIBUTES_INFO.filter((info) => info.attributes.includes("str")).map((info) => ({ ref: info.ref, multiplier: 5 / 10, keep: !0 }))
      ]
    },
    {
      pseudo: stat("+# total maximum Mana"),
      stats: [
        { ref: stat("+# to maximum Mana"), required: !0 },
        ...ATTRIBUTES_INFO.filter((info) => info.attributes.includes("int")).map((info) => ({ ref: info.ref, multiplier: 5 / 10, keep: !0 }))
      ]
    },
    {
      pseudo: stat("#% total increased maximum Energy Shield"),
      stats: [
        { ref: stat("#% increased maximum Energy Shield") }
      ]
    },
    {
      pseudo: stat("+# total maximum Energy Shield"),
      stats: [
        { ref: stat("+# to maximum Energy Shield") }
        // global
      ]
    },
    {
      pseudo: stat("+#% total Attack Speed"),
      stats: [
        { ref: stat("#% increased Attack Speed") }
        // global
        // { ref: stat('#% increased Attack and Cast Speed') }
      ]
    },
    {
      pseudo: stat("+#% total Cast Speed"),
      stats: [
        { ref: stat("#% increased Cast Speed") }
        // { ref: stat('#% increased Attack and Cast Speed') }
      ]
    },
    {
      pseudo: stat("#% increased Movement Speed"),
      stats: [
        { ref: stat("#% increased Movement Speed") }
      ]
    },
    {
      pseudo: stat("#% total increased Physical Damage"),
      stats: [
        { ref: stat("#% increased Global Physical Damage") }
      ]
    },
    {
      pseudo: stat("+#% Global Critical Strike Chance"),
      group: "global_crit_chance",
      stats: [
        { ref: stat("#% increased Global Critical Strike Chance") }
      ]
    },
    {
      pseudo: stat("+#% total Critical Strike Chance for Spells"),
      replaces: "global_crit_chance",
      stats: [
        { ref: stat("#% increased Spell Critical Strike Chance"), required: !0 },
        { ref: stat("#% increased Global Critical Strike Chance") }
      ]
    },
    {
      pseudo: stat("+#% Global Critical Strike Multiplier"),
      stats: [
        { ref: stat("+#% to Global Critical Strike Multiplier") }
      ]
    },
    {
      pseudo: stat("#% increased Elemental Damage"),
      group: "incr_ele_dmg",
      stats: [
        { ref: stat("#% increased Elemental Damage") }
      ]
    },
    {
      pseudo: stat("#% increased Lightning Damage"),
      replaces: "incr_ele_dmg",
      stats: [
        { ref: stat("#% increased Lightning Damage"), required: !0 },
        { ref: stat("#% increased Elemental Damage") }
      ]
    },
    {
      pseudo: stat("#% increased Cold Damage"),
      replaces: "incr_ele_dmg",
      stats: [
        { ref: stat("#% increased Cold Damage"), required: !0 },
        { ref: stat("#% increased Elemental Damage") }
      ]
    },
    {
      pseudo: stat("#% increased Fire Damage"),
      group: "incr_fire_dmg",
      replaces: "incr_ele_dmg",
      stats: [
        { ref: stat("#% increased Fire Damage"), required: !0 },
        { ref: stat("#% increased Elemental Damage") }
      ]
    },
    {
      pseudo: stat("#% increased Spell Damage"),
      group: "incr_spell_dmg",
      stats: [
        { ref: stat("#% increased Spell Damage") }
      ]
    },
    {
      pseudo: stat("#% increased Lightning Spell Damage"),
      replaces: "incr_spell_dmg",
      stats: [
        { ref: stat("#% increased Lightning Spell Damage"), required: !0 },
        { ref: stat("#% increased Spell Damage") }
      ]
    },
    {
      pseudo: stat("#% increased Cold Spell Damage"),
      replaces: "incr_spell_dmg",
      stats: [
        { ref: stat("#% increased Cold Spell Damage"), required: !0 },
        { ref: stat("#% increased Spell Damage") }
      ]
    },
    {
      pseudo: stat("#% increased Fire Spell Damage"),
      replaces: "incr_spell_dmg",
      stats: [
        { ref: stat("#% increased Fire Spell Damage"), required: !0 },
        { ref: stat("#% increased Spell Damage") }
      ]
    },
    {
      pseudo: stat("#% increased Elemental Damage with Attack Skills"),
      replaces: "incr_ele_dmg",
      stats: [
        { ref: stat("#% increased Elemental Damage with Attack Skills"), required: !0 },
        { ref: stat("#% increased Elemental Damage") }
      ]
    },
    {
      pseudo: stat("#% increased Burning Damage"),
      replaces: "incr_fire_dmg",
      stats: [
        { ref: stat("#% increased Burning Damage"), required: !0 },
        { ref: stat("#% increased Fire Damage") },
        { ref: stat("#% increased Elemental Damage") }
      ]
    },
    {
      pseudo: stat("# Life Regenerated per Second"),
      stats: [
        { ref: stat("Regenerate # Life per second") }
      ]
    },
    {
      pseudo: stat("#% of Life Regenerated per Second"),
      stats: [
        { ref: stat("Regenerate #% of Life per second") }
      ]
    },
    {
      pseudo: stat("#% of Physical Attack Damage Leeched as Life"),
      stats: [
        { ref: stat("#% of Physical Attack Damage Leeched as Life") }
      ]
    },
    {
      pseudo: stat("#% of Physical Attack Damage Leeched as Mana"),
      stats: [
        { ref: stat("#% of Physical Attack Damage Leeched as Mana") }
      ]
    },
    {
      pseudo: stat("#% increased Mana Regeneration Rate"),
      stats: [
        { ref: stat("#% increased Mana Regeneration Rate") }
      ]
    }
  ];
  function filterPseudo(ctx) {
    let filterByGroup = /* @__PURE__ */ new Map(), appliedRules = [];
    rulesLoop:
      for (let rule of PSEUDO_RULES) {
        let sources = filterPseudoSources(ctx.statsByType, ({ stat: stat2 }, source2) => {
          let info = rule.stats.find((info2) => info2.ref === stat2.ref);
          if (!info) return null;
          let multi = info.multiplier ?? 1;
          return {
            ...source2,
            contributes: {
              value: source2.contributes.value * multi,
              min: source2.contributes.min * multi,
              max: source2.contributes.max * multi
            }
          };
        });
        if (!sources.length) continue;
        if (rule.stats.some((s2) => s2.required)) {
          for (let stat2 of rule.stats)
            if (stat2.required && !sources.some((source2) => source2.stat.stat.ref === stat2.ref))
              continue rulesLoop;
        }
        if (ctx.item.rarity === "Unique" /* Unique */) {
          if (ctx.item.isCorrupted) {
            if (sources.length < 2) continue;
          } else if (sources.filter((source2) => source2.modifier.info.type === "explicit" /* Explicit */).length < 2) continue;
        }
        let filter = calculatedStatToFilter({
          stat: pseudoStatByRef(rule.pseudo),
          type: "pseudo" /* Pseudo */,
          sources
        }, ctx.searchInRange, ctx.item);
        if (filter.disabled = rule.disabled ?? !0, rule.mutate && rule.mutate(filter), ctx.filters.push(filter), appliedRules.push(rule), rule.replaces && filterByGroup.has(rule.replaces)) {
          let replacedFilters = filterByGroup.get(rule.replaces);
          ctx.filters = ctx.filters.filter((filter2) => !replacedFilters.includes(filter2));
        }
        rule.group && (filterByGroup.has(rule.group) ? filterByGroup.get(rule.group).push(filter) : filterByGroup.set(rule.group, [filter]));
      }
    if (ctx.statsByType = ctx.statsByType.filter((m) => !appliedRules.some((rule) => rule.stats.some(({ ref, keep }) => m.stat.ref === ref && !keep))), filterByGroup.has("to_x_ele_res")) {
      let resFilters = filterByGroup.get("to_x_ele_res");
      resFilters.sort((a, b) => b.roll.value - a.roll.value);
      let maxFilter = resFilters[0]?.roll?.value === resFilters[1]?.roll?.value ? void 0 : resFilters[0];
      maxFilter && (maxFilter.hidden = "filters.hide_ele_res"), ctx.filters = ctx.filters.filter((filter) => !resFilters.includes(filter) || filter === maxFilter);
    }
    if (filterByGroup.has("to_x_attr")) {
      let attrFilters = filterByGroup.get("to_x_attr");
      if (attrFilters.sort((a, b) => b.roll.value - a.roll.value), attrFilters.length === 3) {
        let toAll = filterByGroup.get("to_all_attrs");
        attrFilters.every((f) => f.roll.value === attrFilters[0].roll.value) && toAll != null ? ctx.filters = ctx.filters.filter((filter) => !attrFilters.includes(filter)) : (toAll != null && (ctx.filters = ctx.filters.filter((filter) => !toAll.includes(filter))), attrFilters[2].roll.value / attrFilters[0].roll.value < 0.3 && (attrFilters[1].roll.value === attrFilters[2].roll.value ? (attrFilters[1].hidden = "hide_attr_same_2nd_n_3rd", attrFilters[2].hidden = "hide_attr_same_2nd_n_3rd") : attrFilters[2].hidden = "hide_attr_smallest_total"));
      }
    }
  }
  function filterPseudoSources(stats, mapFn) {
    let out = [];
    for (let calc of stats)
      for (let source2 of calc.sources) {
        let result = mapFn(calc, source2);
        result && out.push(result);
      }
    return out;
  }

  // poe1/src/web/price-check/filters/pseudo/atzoatl-rules.ts
  var HIDDEN_GREEDY = "filters.hide_greedy", RULES = [
    { ref: stat("Has Room: Banquet Hall"), remove: !0 },
    { ref: stat("Has Room: Antechamber"), remove: !0 },
    { ref: stat("Has Room: Passageways"), remove: !0 },
    { ref: stat("Has Room: Cloister"), remove: !0 },
    { ref: stat("Has Room: Tunnels"), remove: !0 },
    { ref: stat("Has Room: Cellar"), remove: !0 },
    { ref: stat("Has Room: Chasm"), remove: !0 },
    { ref: stat("Has Room: Halls"), remove: !0 },
    { ref: stat("Has Room: Tombs"), remove: !0 },
    { ref: stat("Has Room: Pits"), remove: !0 },
    { ref: stat("Has Room: Shrine of Empowerment (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Sanctum of Unity (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Temple Nexus (Tier 3)"), remove: !0 },
    { ref: stat("Has Room: Explosives Room (Tier 1)"), remove: !0, explosivesRoom: !0 },
    { ref: stat("Has Room: Demolition Lab (Tier 2)"), remove: !0, explosivesRoom: !0 },
    { ref: stat("Has Room: Shrine of Unmaking (Tier 3)"), remove: !0, explosivesRoom: !0 },
    // TierApex
    { ref: stat("Has Room: Apex of Atzoatl"), disabled: !1 },
    // Tier0
    { ref: stat("Has Room: Corruption Chamber (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Catalyst of Corruption (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Locus of Corruption (Tier 3)"), disabled: !1 },
    // Tier0
    { ref: stat("Has Room: Gemcutter's Workshop (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Department of Thaumaturgy (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Doryani's Institute (Tier 3)"), disabled: !1 },
    // Tier0
    { ref: stat("Has Room: Sacrificial Chamber (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Hall of Offerings (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Apex of Ascension (Tier 3)"), disabled: !1 },
    // Tier1
    { ref: stat("Has Room: Vault (Tier 1)"), hidden: HIDDEN_GREEDY },
    { ref: stat("Has Room: Treasury (Tier 2)") },
    { ref: stat("Has Room: Wealth of the Vaal (Tier 3)"), disabled: !1 },
    // Tier1
    { ref: stat("Has Room: Surveyor's Study (Tier 1)"), hidden: HIDDEN_GREEDY },
    { ref: stat("Has Room: Office of Cartography (Tier 2)") },
    { ref: stat("Has Room: Atlas of Worlds (Tier 3)") },
    // Tier1
    { ref: stat("Has Room: Hall of Mettle (Tier 1)"), hidden: HIDDEN_GREEDY },
    { ref: stat("Has Room: Hall of Heroes (Tier 2)") },
    { ref: stat("Has Room: Hall of Legends (Tier 3)") },
    // Tier2
    { ref: stat("Has Room: Storage Room (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Warehouses (Tier 2)"), hidden: HIDDEN_GREEDY },
    { ref: stat("Has Room: Museum of Artefacts (Tier 3)") },
    // Tier2
    { ref: stat("Has Room: Guardhouse (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Barracks (Tier 2)"), hidden: HIDDEN_GREEDY },
    { ref: stat("Has Room: Hall of War (Tier 3)") },
    // Tier2
    { ref: stat("Has Room: Workshop (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Engineering Department (Tier 2)"), hidden: HIDDEN_GREEDY },
    { ref: stat("Has Room: Factory (Tier 3)") },
    // Tier2
    { ref: stat("Has Room: Royal Meeting Room (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Hall of Lords (Tier 2)"), hidden: HIDDEN_GREEDY },
    { ref: stat("Has Room: Throne of Atziri (Tier 3)") },
    // Tier2
    { ref: stat("Has Room: Torment Cells (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Torture Cages (Tier 2)"), hidden: HIDDEN_GREEDY },
    { ref: stat("Has Room: Sadist's Den (Tier 3)") },
    // Tier2
    { ref: stat("Has Room: Strongbox Chamber (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Hall of Locks (Tier 2)"), hidden: HIDDEN_GREEDY },
    { ref: stat("Has Room: Court of Sealed Death (Tier 3)") },
    // Tier2
    { ref: stat("Has Room: Jeweller's Workshop (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Jewellery Forge (Tier 2)"), hidden: HIDDEN_GREEDY },
    { ref: stat("Has Room: Glittering Halls (Tier 3)") },
    // Tier2
    { ref: stat("Has Room: Splinter Research Lab (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Breach Containment Chamber (Tier 2)"), hidden: HIDDEN_GREEDY },
    { ref: stat("Has Room: House of the Others (Tier 3)") },
    // Tier3
    { ref: stat("Has Room: Tempest Generator (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Hurricane Engine (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Storm of Corruption (Tier 3)"), hidden: HIDDEN_GREEDY },
    // Tier3
    { ref: stat("Has Room: Armourer's Workshop (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Armoury (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Chamber of Iron (Tier 3)"), hidden: HIDDEN_GREEDY },
    // Tier3
    { ref: stat("Has Room: Sparring Room (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Arena of Valour (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Hall of Champions (Tier 3)"), hidden: HIDDEN_GREEDY },
    // Tier3
    { ref: stat("Has Room: Poison Garden (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Cultivar Chamber (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Toxic Grove (Tier 3)"), hidden: HIDDEN_GREEDY },
    // Tier3
    { ref: stat("Has Room: Hatchery (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Automaton Lab (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Hybridisation Chamber (Tier 3)"), hidden: HIDDEN_GREEDY },
    // Tier3
    { ref: stat("Has Room: Trap Workshop (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Temple Defense Workshop (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Defense Research Lab (Tier 3)"), hidden: HIDDEN_GREEDY },
    // Tier3
    { ref: stat("Has Room: Flame Workshop (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Omnitect Forge (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Crucible of Flame (Tier 3)"), hidden: HIDDEN_GREEDY },
    // Tier3
    { ref: stat("Has Room: Lightning Workshop (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Omnitect Reactor Plant (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Conduit of Lightning (Tier 3)"), hidden: HIDDEN_GREEDY },
    // Tier3
    { ref: stat("Has Room: Pools of Restoration (Tier 1)"), remove: !0 },
    { ref: stat("Has Room: Sanctum of Vitality (Tier 2)"), remove: !0 },
    { ref: stat("Has Room: Sanctum of Immortality (Tier 3)"), hidden: HIDDEN_GREEDY }
  ];
  function applyRules(filters) {
    for (let filter of filters)
      filter.disabled = !0;
    let hasExplosives = RULES.filter((rule) => rule.explosivesRoom).some((rule) => filters.some((filter) => filter.statRef === rule.ref && filter.option.value === 1 /* Open */));
    for (let rule of RULES) {
      let index = filters.findIndex((filter2) => filter2.statRef === rule.ref);
      if (index === -1) continue;
      let filter = filters[index], isObstructed = filter.option.value === 2 /* Obstructed */;
      if (rule.remove || isObstructed && !hasExplosives) {
        filters.splice(index, 1);
        continue;
      }
      rule.hidden !== void 0 && (filter.hidden = rule.hidden), rule.disabled !== void 0 && (filter.disabled = rule.disabled), isObstructed && (filter.option = void 0);
    }
  }

  // poe1/src/web/price-check/filters/pseudo/reflection-rules.ts
  var RULES2 = [
    { ref: stat("Reflection of the Breachlord (Difficulty #)") },
    { ref: stat("Reflection of Delirium (Difficulty #)"), difficulty: "any" },
    { ref: stat("Reflection of Tyranny (Difficulty #)") },
    { ref: stat("Reflection of the Trove (Difficulty #)") },
    { ref: stat("Reflection of Thralldom (Difficulty #)") },
    { ref: stat("Reflection of Phaaryl (Difficulty #)") },
    { ref: stat("Reflection of Perverted Faith (Difficulty #)") },
    { ref: stat("Reflection of Kalandra (Difficulty #)"), disabled: !1 },
    { ref: stat("Reflection of Experimentation (Difficulty #)") },
    { ref: stat("Reflection of the Sun (Difficulty #)"), disabled: !1 },
    { ref: stat("Reflection of the Monolith (Difficulty #)") },
    { ref: stat("Reflection of the Nightmare (Difficulty #)") },
    { ref: stat("Reflection of Azurite (Difficulty #)") },
    { ref: stat("Reflection of Paradise (Difficulty #)"), disabled: !1 },
    { ref: stat("Reflection of Angling (Difficulty #)"), disabled: !1 }
  ];
  function applyRules2(filters) {
    for (let i = 0; i < filters.length; ) {
      let filter = filters[i], rule = RULES2.find((rule2) => rule2.ref === filter.statRef);
      if (rule)
        rule.difficulty === "any" && (filter.roll = void 0), rule.disabled !== void 0 && (filter.disabled = rule.disabled);
      else if (filter.roll.value < 8) {
        filters.splice(i, 1);
        continue;
      } else
        filter.hidden = "low_tier_reflection";
      i += 1;
    }
  }

  // poe1/src/web/price-check/filters/pseudo/maps.ts
  var PSEUDO = {
    MORE_MAPS: stat("More Maps: #%"),
    // exile-appraiser: 2026-11-16 恢復(3.30 聖甲蟲改名綢帶,地圖仍有這一行;交易站條件 id 沒變)
    MORE_SCARABS: stat("More Scarabs: #%"),
    MORE_DIVINATION_CARDS: stat("More Divination Cards: #%"),
    MORE_CURRENCY: stat("More Currency: #%"),
    EXPLICIT_MODIFIERS: stat("# Modifiers")
  }, VALDO_LETHAL_STATS = [
    stat("Players who Die in area are sent to the Void")
  ];
  function areaProps({ disabled }, ctx) {
    let { item } = ctx;
    item.areaItemQuantity && ctx.filters.push(propToFilter({
      ref: "Item Quantity: +#%",
      tradeId: "item.map_item_quantity",
      roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.areaItemQuantity },
      sources: [],
      disabled: disabled.itemQuantity
    }, ctx)), item.areaAtlasDrops && ctx.filters.push(propToFilter({
      ref: "Atlas Drops: +#%",
      tradeId: "item.map_atlas_drops",
      roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.areaAtlasDrops },
      sources: [],
      disabled: disabled.atlasDrops
    }, ctx)), item.areaItemRarity && ctx.filters.push(propToFilter({
      ref: "Item Rarity: +#%",
      tradeId: "item.map_item_rarity",
      roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.areaItemRarity },
      sources: [],
      disabled: disabled.itemRarity
    }, ctx)), item.areaPackSize && ctx.filters.push(propToFilter({
      ref: "Monster Pack Size: +#%",
      tradeId: "item.map_pack_size",
      roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.areaPackSize },
      sources: [],
      disabled: disabled.packSize
    }, ctx));
  }
  function mapProps(bulk, ctx) {
    let { item } = ctx;
    if (item.category !== "Map" /* Map */ || item.mapCompletionReward || item.rarity === "Unique" /* Unique */) return;
    if (!bulk) {
      let hasValuableDrops = !!(item.mapMoreMaps || item.mapMoreScarabs || item.mapMoreCurrency || item.mapMoreDivCards);
      areaProps({
        disabled: {
          itemQuantity: !1,
          atlasDrops: !0,
          // exile-appraiser: 2026-11-18 使用者:保留但預設不勾
          itemRarity: hasValuableDrops,
          packSize: !1
        }
      }, ctx), item.mapMoreMaps && ctx.filters.push(noSourcePseudoToFilter({
        pseudo: pseudoStatByRef(PSEUDO.MORE_MAPS),
        roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.mapMoreMaps },
        // 本 fork:更多地圖與其他三種 more-drops 同類,預設一律勾選(回歸網 map-price-mods)
        disabled: !1
      }, ctx)), item.mapMoreScarabs && ctx.filters.push(noSourcePseudoToFilter({
        pseudo: pseudoStatByRef(PSEUDO.MORE_SCARABS),
        roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.mapMoreScarabs },
        disabled: !1
      }, ctx)), item.mapMoreCurrency && ctx.filters.push(noSourcePseudoToFilter({
        pseudo: pseudoStatByRef(PSEUDO.MORE_CURRENCY),
        roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.mapMoreCurrency },
        disabled: !1
      }, ctx)), item.mapMoreDivCards && ctx.filters.push(noSourcePseudoToFilter({
        pseudo: pseudoStatByRef(PSEUDO.MORE_DIVINATION_CARDS),
        roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.mapMoreDivCards },
        disabled: !1
      }, ctx));
    }
    let explicitMods = item.newMods.filter((mod) => mod.info.generation === "prefix" || mod.info.generation === "suffix");
    explicitMods.length === 8 && ctx.filters.push(noSourcePseudoToFilter({
      pseudo: pseudoStatByRef(PSEUDO.EXPLICIT_MODIFIERS),
      roll: { min: 0, max: 8, value: explicitMods.length },
      disabled: !1
    }, { ...ctx, searchInRange: 0 }));
  }
  function chartProps(bulk, ctx) {
    let { item } = ctx;
    bulk || item.category !== "Chart" /* Chart */ || (areaProps({
      disabled: {
        itemQuantity: !1,
        atlasDrops: !0,
        // exile-appraiser: 2026-11-18 同地圖:保留但預設不勾
        itemRarity: !1,
        packSize: !1
      }
    }, ctx), item.chartSulphur && ctx.filters.push(propToFilter({
      ref: "Dead Man's Sulphur: +#%",
      tradeId: "item.chart_sulphur",
      roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.chartSulphur },
      sources: [],
      disabled: !1
    }, ctx)));
  }
  function valdoBadMods(ctx) {
    if (ctx.item.mapCompletionReward)
      for (let lethalStatRef of VALDO_LETHAL_STATS) {
        if (ctx.item.statsByType.some((calc) => calc.stat.ref === lethalStatRef)) continue;
        let lethalStat = findAndResolveByRef(lethalStatRef, "explicit" /* Explicit */, ctx.item.category), filter = statToNotFilter({
          stat: lethalStat,
          type: "explicit" /* Explicit */,
          disabled: !1
        });
        ctx.filters.push(filter);
      }
  }

  // poe1/src/web/price-check/filters/pseudo/flasks.ts
  var STATS = {
    INCR_CHARGE_RECOVERY: stat("#% increased Charge Recovery"),
    INCR_EFFECT: stat("#% increased effect")
  };
  function applyFlaskHybridMod(ctx) {
    if (!(ctx.item.rarity === "Magic" /* Magic */ && ctx.filters.some((filter2) => filter2.statRef === STATS.INCR_CHARGE_RECOVERY) && !ctx.filters.some((filter2) => filter2.statRef === STATS.INCR_EFFECT))) return;
    let effectStat = findAndResolveByRef(STATS.INCR_EFFECT, "explicit" /* Explicit */, ctx.item.category), filter = statToNotFilter({
      stat: effectStat,
      type: "explicit" /* Explicit */,
      negateString: !0,
      disabled: !1
    }), insertAfter = ctx.filters.findIndex((filter2) => filter2.statRef === STATS.INCR_CHARGE_RECOVERY);
    ctx.filters.splice(insertAfter + 1, 0, filter);
  }

  // poe1/src/web/price-check/filters/pseudo/heist.ts
  var PSEUDO2 = {
    ENCHANT_MODS: stat("# Enchant Modifiers")
  };
  function applyHeistRules(ctx) {
    applyContractRules(ctx), applyBlueprintRules(ctx);
  }
  function applyContractRules(ctx) {
    if (ctx.item.category !== "Heist Contract" /* HeistContract */ || ctx.item.rarity === "Unique" /* Unique */) return;
    let { item } = ctx;
    if (item.heistContract?.requiredJob && item.heistContract.jobLevel) {
      let internalId;
      switch (item.heistContract.requiredJob) {
        case "Lockpicking":
          internalId = "item.heist_job_lockpicking";
          break;
        case "Brute Force":
          internalId = "item.heist_job_bruteforce";
          break;
        case "Perception":
          internalId = "item.heist_job_perception";
          break;
        case "Demolition":
          internalId = "item.heist_job_demolition";
          break;
        case "Counter-Thaumaturgy":
          internalId = "item.heist_job_counterthaumaturgy";
          break;
        case "Trap Disarmament":
          internalId = "item.heist_job_trapdisarmament";
          break;
        case "Agility":
          internalId = "item.heist_job_agility";
          break;
        case "Deception":
          internalId = "item.heist_job_deception";
          break;
        case "Engineering":
          internalId = "item.heist_job_engineering";
          break;
      }
      ctx.filters.push(propToFilter({
        ref: internalId,
        tradeId: internalId,
        roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.heistContract.jobLevel },
        sources: [],
        disabled: !1
      }, { ...ctx, searchInRange: 0 }));
    }
    item.heistContract?.targetValue === "Priceless" && ctx.filters.push(propToFilter({
      ref: "Heist Target: Priceless",
      tradeId: "item.heist_target_priceless",
      roll: void 0,
      sources: [],
      disabled: !1
    }, ctx));
  }
  function applyBlueprintRules(ctx) {
    if (ctx.item.category !== "Heist Blueprint" /* HeistBlueprint */ || ctx.item.rarity === "Unique" /* Unique */) return;
    if (!ctx.filters.some((filter) => filter.tag === "enchant" /* Enchant */)) {
      let filter = statToNotFilter({
        stat: pseudoStatByRef(PSEUDO2.ENCHANT_MODS),
        type: "pseudo" /* Pseudo */,
        disabled: !1
      });
      ctx.filters.push(filter);
    }
    let { item } = ctx;
    ctx.filters.push(propToFilter({
      ref: "Wings Revealed: #",
      tradeId: "item.heist_wings_revealed",
      roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.heistBlueprint.wingsRevealed },
      sources: [],
      disabled: !1
    }, { ...ctx, searchInRange: 0 })), ctx.filters.push(propToFilter({
      ref: "Total Wings: #",
      tradeId: "item.heist_wings_total",
      roll: { min: 0, max: Number.MAX_SAFE_INTEGER, value: item.heistBlueprint.wingsTotal },
      sources: [],
      disabled: !1
    }, { ...ctx, searchInRange: 0 }));
  }

  // poe1/src/web/price-check/filters/pseudo/timeless-jewel.ts
  function filterTimelessJewelKeystones(ctx) {
    let treeSeedStat = ctx.statsByType.find((calc) => calc.stat.better === 0 /* NotComparable */ && calc.stat.modFamily != null);
    if (!treeSeedStat) return;
    let group = {
      group: "one",
      expanded: !0,
      meta: metaCountOneFilter({ disabled: !1 }),
      stats: []
    };
    for (let familyStatRef of treeSeedStat.stat.modFamily) {
      let calc = treeSeedStat;
      if (familyStatRef !== treeSeedStat.stat.ref) {
        let familyStat = findAndResolveByRef(familyStatRef, treeSeedStat.type, ctx.item.category);
        calc = sumStatsByModType([{
          info: treeSeedStat.sources[0].modifier.info,
          stats: [{
            stat: familyStat,
            translation: familyStat.matchers[0],
            roll: calc.sources[0].stat.roll
          }]
        }])[0];
      }
      let filter = calculatedStatToFilter(calc, ctx.searchInRange, ctx.item);
      familyStatRef !== treeSeedStat.stat.ref && (filter.tag = "pseudo" /* Pseudo */, filter.disabled = !0), group.stats.push(filter);
    }
    ctx.statsByType = ctx.statsByType.filter((stat2) => stat2 !== treeSeedStat), ctx.groups.push(group);
  }

  // poe1/src/web/price-check/filters/pseudo/anointments.ts
  var OILS = [
    "Prismatic Oil",
    "Clear Oil",
    "Sepia Oil",
    "Amber Oil",
    "Verdant Oil",
    "Teal Oil",
    "Azure Oil",
    "Indigo Oil",
    "Violet Oil",
    "Crimson Oil",
    "Black Oil",
    "Opalescent Oil",
    "Silver Oil",
    "Golden Oil"
  ];
  function decodeOils(calc) {
    if (calc.type !== "enchant" /* Enchant */) return;
    let encoded;
    return calc.stat.anointments && (calc.stat.anointments.length === 1 ? encoded = calc.stat.anointments[0].oils : encoded = calc.stat.anointments.find((anoint) => anoint.roll === calc.sources[0].stat.roll?.value)?.oils), encoded ? encoded.split(",").map(Number).sort((a, b) => b - a).map((idx) => OILS[idx]) : void 0;
  }
  function applyAnointmentRules(filters, item) {
    let anointment = filters.find((filter) => filter.oils);
    if (anointment) {
      if (item.talismanTier)
        anointment.disabled = !1;
      else if (!item.isCorrupted && !item.isMirrored) {
        let oils = anointment.oils;
        oils[0] !== "Golden Oil" && oils[0] !== "Silver Oil" && (anointment.hidden = "filters.hide_anointment", anointment.disabled = !0);
      }
    }
  }

  // poe1/src/web/price-check/filters/create-stat-filters.ts
  function createExactStatFilters(item, statsByType, opts) {
    if (item.info.area?.blighted || item.category === "Invitation" /* Invitation */) return [];
    let keepByType = ["pseudo" /* Pseudo */, "fractured" /* Fractured */, "enchant" /* Enchant */, "necropolis" /* Necropolis */, "imbued" /* Imbued */];
    !item.influences.length && !item.isFractured && item.category !== "Tincture" /* Tincture */ && item.category !== "Idol" /* Idol */ && item.category !== "Chart" /* Chart */ && keepByType.push("implicit" /* Implicit */), item.rarity === "Magic" /* Magic */ && item.category !== "Cluster Jewel" /* ClusterJewel */ && item.category !== "Map" /* Map */ && item.category !== "Heist Contract" /* HeistContract */ && item.category !== "Heist Blueprint" /* HeistBlueprint */ && item.category !== "Chart" /* Chart */ && item.category !== "Sentinel" /* Sentinel */ ? keepByType.push("explicit" /* Explicit */) : item.rarity === "Rare" /* Rare */ && (item.category === "Idol" /* Idol */ || // 稀有地圖的詞綴上游整批不收,所以「釋界干擾玩家」「區域內含有不穩定的惡魔觸手」
    // 這些決定要不要買的詞綴**連勾都勾不到**。收進來但預設不勾(見下方地圖分支),
    // 送出的查詢因此與收之前逐字相同,只是多了可勾的選項。
    item.category === "Map" /* Map */) && keepByType.push("explicit" /* Explicit */), item.category === "Flask" /* Flask */ && keepByType.push("crafted" /* Crafted */);
    let ctx = {
      item,
      searchInRange: opts.mode !== "props" ? Math.min(2, opts.searchStatRange) : opts.searchStatRange,
      filters: [],
      groups: [],
      statsByType: statsByType.filter((calc) => keepByType.includes(calc.type))
    };
    if (filterBasePercentile(ctx), filterMemoryStrands(ctx), mapProps(opts.mode === "bulk", ctx), chartProps(opts.mode === "bulk", ctx), valdoBadMods(ctx), ctx.filters.push(
      ...ctx.statsByType.map((mod) => calculatedStatToFilter(mod, ctx.searchInRange, item))
    ), item.info.refName === "Chronicle of Atzoatl")
      return applyRules(ctx.filters), ctx.filters;
    if (item.info.refName === "Mirrored Tablet")
      return applyRules2(ctx.filters), ctx.filters;
    if (item.category === "Map" /* Map */) {
      for (let filter of ctx.filters) {
        if (filter.tag === "property" /* Property */ || filter.tag === "pseudo" /* Pseudo */) continue;
        let isRandomRareMapMod = item.rarity === "Rare" /* Rare */ && filter.tag === "explicit" /* Explicit */;
        filter.disabled = isRandomRareMapMod, isRandomRareMapMod && (filter.hidden = "filters.hide_map_random_mod");
      }
      return ctx.filters;
    }
    for (let filter of ctx.filters)
      filter.not || (filter.hidden = void 0, filter.tag === "explicit" /* Explicit */ ? filter.disabled = !filter.sources.some(
        (source2) => source2.modifier.info.tier != null && source2.modifier.info.tier <= 2
      ) : filter.tag !== "property" /* Property */ && filter.tag !== "pseudo" /* Pseudo */ && (filter.disabled = !1), filter.statRef === "# uses remaining" && (filter.roll.min = filter.roll.value, filter.roll.default.min = filter.roll.value, filter.roll.default.max = filter.roll.value));
    return item.category === "Cluster Jewel" /* ClusterJewel */ && applyClusterJewelRules(ctx.filters, !0), item.category === "Heist Contract" /* HeistContract */ || item.category === "Heist Blueprint" /* HeistBlueprint */ ? applyHeistRules(ctx) : item.category === "Flask" /* Flask */ ? (applyFlaskRules(ctx.filters), applyFlaskHybridMod(ctx)) : item.category === "Memory Line" /* MemoryLine */ || item.category === "Sanctum Relic" /* SanctumRelic */ || item.category === "Charm" /* Charm */ ? enableAllFilters(ctx.filters) : item.category === "Idol" /* Idol */ && enableGoodRolledFilters(ctx.filters, 0.66), ctx.filters;
  }
  function initUiModFilters(item, opts) {
    let ctx = {
      item,
      filters: [],
      groups: [],
      searchInRange: item.rarity === "Normal" /* Normal */ ? 100 : opts.searchStatRange,
      statsByType: item.statsByType.map((calc) => calc.type === "fractured" /* Fractured */ && calc.stat.trade.ids.explicit ? { ...calc, type: "explicit" /* Explicit */ } : calc)
    }, beforeProps = ctx.statsByType;
    if (filterEquipmentProps(ctx), pushAggregatedRows(ctx, beforeProps.filter((m) => !ctx.statsByType.includes(m))), item.rarity === "Unique" /* Unique */ && filterBasePercentile(ctx), filterMemoryStrands(ctx, "hide_memory_strands"), item.info.refName !== "Split Personality") {
      let beforePseudo = ctx.statsByType;
      filterPseudo(ctx), pushAggregatedRows(ctx, beforePseudo.filter((m) => !ctx.statsByType.includes(m)));
    }
    return item.uniqueBase?.refName === "Timeless Jewel" && filterTimelessJewelKeystones(ctx), !item.isCorrupted && !item.isMirrored && (ctx.statsByType = ctx.statsByType.filter((mod) => mod.type !== "fractured" /* Fractured */), ctx.statsByType.push(...item.statsByType.filter((mod) => mod.type === "fractured" /* Fractured */))), item.isVeiled && (ctx.statsByType = ctx.statsByType.filter((mod) => mod.type !== "veiled" /* Veiled */)), ctx.filters.push(
      ...ctx.statsByType.map((mod) => calculatedStatToFilter(mod, ctx.searchInRange, item))
    ), item.isVeiled && ctx.filters.forEach((filter) => {
      filter.disabled = !0;
    }), finalFilterTweaks(ctx), [...ctx.filters, ...ctx.groups];
  }
  function pushAggregatedRows(ctx, eaten) {
    let hasTwins2 = !ctx.item.isCorrupted && !ctx.item.isMirrored;
    for (let calc of eaten) {
      if (hasTwins2 && calc.type === "fractured" /* Fractured */ || !calc.stat.trade.ids[calc.type]?.length) continue;
      let filter = calculatedStatToFilter(calc, ctx.searchInRange, ctx.item);
      filter.disabled = !0, filter.revealed = !0, filter.fromAggregate = !0, ctx.filters.push(filter);
    }
  }
  function calculatedStatToFilter(calc, percent, item) {
    let { stat: stat2, sources, type } = calc, filter;
    stat2.trade.option && (filter = {
      tradeId: stat2.trade.ids[type],
      statRef: stat2.ref,
      text: sources[0].stat.translation.string,
      tag: type === "enchant" /* Enchant */ ? "enchant" /* Enchant */ : "variant" /* Variant */,
      sources,
      option: {
        value: sources[0].contributes.value
      },
      disabled: !1
    });
    let roll = statSourcesTotal(
      calc.sources,
      item.info.refName === "Mirrored Tablet" ? "max" : "sum"
    ), translation = translateStatWithRoll(calc, roll);
    if (filter ??= {
      tradeId: stat2.trade.ids[type],
      statRef: stat2.ref,
      text: translation.string,
      tag: type,
      oils: decodeOils(calc),
      sources,
      roll: void 0,
      disabled: !0
    }, calc.stat.better === 0 /* NotComparable */ && (type !== "enchant" /* Enchant */ && (filter.tag = "variant" /* Variant */), filter.oils || (filter.disabled = !1)), type === "implicit" /* Implicit */ ? sources.some((s2) => s2.modifier.info.generation === "corrupted") ? filter.tag = "corrupted" /* Corrupted */ : sources.some((s2) => s2.modifier.info.generation === "eldritch") ? filter.tag = "eldritch" /* Eldritch */ : sources.some((s2) => s2.modifier.info.generation === "vestigial") ? filter.tag = "vestigial" /* Vestigial */ : item.isSynthesised && (filter.tag = "synthesised" /* Synthesised */) : type === "explicit" /* Explicit */ && (item.info.unique && (item.info.unique.fixedStats ? item.info.unique.fixedStats.includes(filter.statRef) || (filter.tag = "variant" /* Variant */) : sources.some(
      (s2) => s2.modifier.info.generation === "prefix" || s2.modifier.info.generation === "suffix"
    ) && (filter.tag = "variant" /* Variant */)), sources.some((s2) => s2.modifier.info.generation === "foulborn") ? filter.tag = "foulborn" /* Foulborn */ : sources.some((s2) => CLIENT_STRINGS.SHAPER_MODS.includes(s2.modifier.info.name)) ? filter.tag = "explicit-shaper" /* Shaper */ : sources.some((s2) => CLIENT_STRINGS.ELDER_MODS.includes(s2.modifier.info.name)) ? filter.tag = "explicit-elder" /* Elder */ : sources.some((s2) => CLIENT_STRINGS.HUNTER_MODS.includes(s2.modifier.info.name)) ? filter.tag = "explicit-hunter" /* Hunter */ : sources.some((s2) => CLIENT_STRINGS.WARLORD_MODS.includes(s2.modifier.info.name)) ? filter.tag = "explicit-warlord" /* Warlord */ : sources.some((s2) => CLIENT_STRINGS.REDEEMER_MODS.includes(s2.modifier.info.name)) ? filter.tag = "explicit-redeemer" /* Redeemer */ : sources.some((s2) => CLIENT_STRINGS.CRUSADER_MODS.includes(s2.modifier.info.name)) ? filter.tag = "explicit-crusader" /* Crusader */ : sources.some((s2) => CLIENT_STRINGS.DELVE_MODS.includes(s2.modifier.info.name)) ? filter.tag = "explicit-delve" /* Delve */ : sources.some((s2) => CLIENT_STRINGS.VEILED_MODS.includes(s2.modifier.info.name)) || (sources.some((s2) => CLIENT_STRINGS.INCURSION_MODS.includes(s2.modifier.info.name)) ? filter.tag = "explicit-incursion" /* Incursion */ : sources.some((s2) => CLIENT_STRINGS.ESSENCE_MODS.includes(s2.modifier.info.name)) ? filter.tag = "explicit-essence" /* Essence */ : sources.some((s2) => CLIENT_STRINGS.INFAMOUS_MODS.includes(s2.modifier.info.name)) && (filter.tag = "explicit-infamous" /* Infamous */))), roll && !filter.option) {
      (item.rarity === "Magic" /* Magic */ && (item.isUnmodifiable || item.isCorrupted || item.isMirrored) || (item.rarity === "Unique" /* Unique */ || item.rarity === "Magic" /* Magic */ && item.category === "Jewel" /* Jewel */ || calc.sources.some(({ modifier }) => modifier.info.tier === 1 && modifier.info.type === "fractured" /* Fractured */)) && (calc.stat.better === 1 /* PositiveRoll */ && roll.value >= roll.max || calc.stat.better === -1 /* NegativeRoll */ && roll.value <= roll.min)) && (percent = 0);
      let goodness;
      calc.stat.better !== 0 /* NotComparable */ && (roll.min === roll.max ? goodness = 1 : (goodness = (roll.value - roll.min) / (roll.max - roll.min), calc.stat.better === -1 /* NegativeRoll */ && (goodness = 1 - goodness)));
      let dp = calc.stat.dp || calc.sources.some((s2) => s2.stat.stat.ref === calc.stat.ref && s2.stat.roll?.dp), filterBounds = {
        min: percentRoll(roll.min, -0, Math.floor, dp),
        max: percentRoll(roll.max, 0, Math.ceil, dp)
      }, filterDefault = calc.stat.better === 0 /* NotComparable */ ? { min: roll.value, max: roll.value } : item.rarity === "Unique" /* Unique */ ? {
        min: percentRollDelta(roll.value, roll.max - roll.min, -percent, Math.floor, dp),
        max: percentRollDelta(roll.value, roll.max - roll.min, +percent, Math.ceil, dp)
      } : {
        min: percentRoll(roll.value, -percent, Math.floor, dp),
        max: percentRoll(roll.value, +percent, Math.ceil, dp)
      };
      filterDefault.min = Math.max(filterDefault.min, filterBounds.min), filterDefault.max = Math.min(filterDefault.max, filterBounds.max), filter.roll = {
        value: roundRoll(roll.value, dp),
        min: void 0,
        max: void 0,
        default: filterDefault,
        bounds: roll.min !== roll.max && calc.stat.better !== 0 /* NotComparable */ ? filterBounds : void 0,
        dp,
        isNegated: !1,
        tradeInvert: calc.stat.trade.inverted,
        goodness
      }, filterFillMinMax(filter.roll, calc.stat.better), translation.negate && filterAdjustmentForNegate(filter.roll);
    }
    return filter;
  }
  function hideNotVariableStat(filter, item) {
    item.rarity !== "Unique" /* Unique */ || filter.tag !== "explicit" /* Explicit */ && filter.tag !== "property" /* Property */ || (filter.roll ? filter.roll.bounds || (filter.roll.min = void 0, filter.roll.max = void 0, filter.hidden = "filters.hide_const_roll", filter.disabled = !0) : (filter.hidden = "filters.hide_const_roll", filter.disabled = !0), item.isFoulborn && (filter.tag === "explicit" /* Explicit */ || filter.tag === "property" /* Property */ && filter.sources.length) && (filter.disabled = !1));
  }
  function filterFillMinMax(roll, better) {
    switch (better) {
      case 1 /* PositiveRoll */:
        roll.min = roll.default.min;
        break;
      case -1 /* NegativeRoll */:
        roll.max = roll.default.max;
        break;
      case 0 /* NotComparable */:
        roll.min = roll.default.min, roll.max = roll.default.max;
        break;
    }
  }
  function filterAdjustmentForNegate(roll) {
    roll.tradeInvert = !roll.tradeInvert, roll.isNegated = !0;
    let swap = structuredClone(roll);
    swap.bounds && roll.bounds && (roll.bounds.min = -1 * swap.bounds.max, roll.bounds.max = -1 * swap.bounds.min), roll.default.min = -1 * swap.default.max, roll.default.max = -1 * swap.default.min, roll.value = -1 * swap.value, roll.min = typeof swap.max == "number" ? -1 * swap.max : void 0, roll.max = typeof swap.min == "number" ? -1 * swap.min : void 0;
  }
  function finalFilterTweaks(ctx) {
    let { item } = ctx;
    item.category === "Cluster Jewel" /* ClusterJewel */ && item.rarity !== "Unique" /* Unique */ ? applyClusterJewelRules(ctx.filters, !1) : item.category === "Flask" /* Flask */ && (applyFlaskRules(ctx.filters), applyFlaskHybridMod(ctx));
    let hasEmptyModifier = showHasEmptyModifier(ctx);
    hasEmptyModifier !== !1 && ctx.filters.push({
      tradeId: ["item.has_empty_modifier"],
      text: "1 Empty or Crafted Modifier",
      statRef: "1 Empty or Crafted Modifier",
      disabled: !0,
      hidden: "filters.hide_empty_mod",
      tag: "pseudo" /* Pseudo */,
      sources: [],
      option: {
        value: hasEmptyModifier
      }
    }), (item.category === "Amulet" /* Amulet */ || item.category === "Ring" /* Ring */) && applyAnointmentRules(ctx.filters, ctx.item);
    for (let filter of ctx.filters)
      hideNotVariableStat(filter, item), filter.tag === "fractured" /* Fractured */ ? ctx.item.statsByType.find((mod2) => mod2.stat.ref === filter.statRef).stat.trade.ids.explicit && (filter.hidden = "filters.hide_for_crafting") : filter.sources[0]?.stat.stat.jewelleryQuality ? filter.hidden = "hide_jewellery_quality" : filter.tag === "implicit" /* Implicit */ ? item.rarity === "Unique" /* Unique */ && !item.isCorrupted && item.category !== "Jewel" /* Jewel */ && (filter.hidden = "hide_unique_base_implicit", filter.disabled = !0) : filter.tag === "property" /* Property */ ? item.rarity === "Unique" /* Unique */ && BASE_PCTL_AFFECTED_IDS.includes(filter.tradeId[0]) && filter.sources.every((source2) => source2.stat.roll?.min === source2.stat.roll?.max) && (item.quality ?? 0) < 21 && (filter.hidden = "hide_variable_by_base_percentile_only", filter.disabled = !0) : (filter.tag === "foulborn" /* Foulborn */ || filter.tag === "vestigial" /* Vestigial */ || filter.tag === "variant" /* Variant */) && !filter.revealed && (filter.disabled = !1);
    let basePercentile = ctx.filters.find((fitler) => fitler.tradeId[0] === "item.base_percentile");
    basePercentile && item.rarity === "Unique" /* Unique */ && ctx.filters.some((filter) => BASE_PCTL_AFFECTED_IDS.includes(filter.tradeId[0]) && !filter.hidden) && (basePercentile.hidden = "hide_redundant", basePercentile.disabled = !0), item.rarity === "Unique" /* Unique */ && ctx.filters.reduce((cnt, filter) => filter.hidden || filter.revealed ? cnt : cnt + 1, 0) <= 3 && enableAllFilters(ctx.filters);
  }
  function applyClusterJewelRules(filters, exact) {
    for (let filter of filters)
      filter.statRef === "# Added Passive Skills are Jewel Sockets" && (filter.hidden = "filters.hide_const_roll", filter.disabled = !0), filter.statRef === "Adds # Passive Skills" && (filter.disabled = !1, filter.roll.value === 4 ? filter.roll.max = 5 : filter.roll.value === 5 && exact ? filter.roll.min = filter.roll.default.min : (filter.roll.value === 3 || filter.roll.value === 6 || filter.roll.value === 10 || filter.roll.value === 11 || filter.roll.value === 12) && (filter.roll.min = filter.roll.default.min, filter.roll.max = void 0));
  }
  function applyFlaskRules(filters) {
    let usedEnkindling = filters.find((filter) => filter.statRef === "Gains no Charges during Flask Effect");
    for (let filter of filters)
      filter.tag === "enchant" /* Enchant */ && !usedEnkindling && (filter.hidden = "hide_harvest_and_instilling", filter.disabled = !0);
  }
  function showHasEmptyModifier(ctx) {
    let { item } = ctx;
    if (item.rarity !== "Rare" /* Rare */ || item.isCorrupted || item.isMirrored) return !1;
    let randomMods = item.newMods.filter((mod) => mod.info.type === "explicit" /* Explicit */ || mod.info.type === "fractured" /* Fractured */ || mod.info.type === "veiled" /* Veiled */ || mod.info.type === "crafted" /* Crafted */), craftedMod = randomMods.find((mod) => mod.info.type === "crafted" /* Crafted */);
    if (randomMods.length === 5 && !craftedMod || randomMods.length === 6 && craftedMod) {
      let prefixes = randomMods.filter((mod) => mod.info.generation === "prefix").length, suffixes = randomMods.filter((mod) => mod.info.generation === "suffix").length;
      if (craftedMod && (craftedMod.info.generation === "prefix" ? prefixes -= 1 : suffixes -= 1), prefixes === 2) return 1 /* Prefix */;
      if (suffixes === 2) return 2 /* Suffix */;
    }
    return !1;
  }
  function enableAllFilters(filters) {
    for (let filter of filters)
      !filter.hidden && !filter.revealed && (filter.disabled = !1);
  }
  function enableGoodRolledFilters(filters, abovePct) {
    for (let filter of filters)
      if (!(filter.hidden || filter.revealed)) {
        if (!filter.roll || filter.roll.goodness == null) {
          filter.disabled = !1;
          continue;
        }
        filter.roll.goodness >= abovePct && (filter.disabled = !1);
      }
  }

  // poe1/src/web/price-check/filters/pseudo/item-property.ts
  var BASE_PCTL_AFFECTED_IDS = ["item.armour", "item.evasion_rating", "item.energy_shield", "item.ward"];
  function filterEquipmentProps(ctx) {
    ARMOUR.has(ctx.item.category) && armourProps(ctx), WEAPON.has(ctx.item.category) && weaponProps(ctx);
  }
  function filterBasePercentile(ctx) {
    ctx.item.basePercentile != null && ctx.filters.push(propToFilter({
      ref: "Base Percentile: #%",
      tradeId: "item.base_percentile",
      roll: { min: 0, max: 100, value: ctx.item.basePercentile },
      sources: [],
      disabled: ctx.item.basePercentile < 50
    }, ctx));
  }
  function filterMemoryStrands(ctx, hidden) {
    ctx.item.memoryStrands != null && ctx.filters.push(propToFilter({
      ref: "Memory Strands: #",
      tradeId: "item.memory_strands",
      roll: { min: 0, max: 100, value: ctx.item.memoryStrands },
      sources: [],
      disabled: ctx.item.memoryStrands < 60 || hidden !== void 0,
      hidden
    }, ctx));
  }
  var ARMOUR_STATS = /* @__PURE__ */ new Set([
    ...QUALITY_STATS.ARMOUR.flat,
    ...QUALITY_STATS.EVASION.flat,
    ...QUALITY_STATS.ENERGY_SHIELD.flat,
    ...QUALITY_STATS.WARD.flat,
    ...QUALITY_STATS.ARMOUR.incr,
    ...QUALITY_STATS.EVASION.incr,
    ...QUALITY_STATS.ENERGY_SHIELD.incr,
    ...QUALITY_STATS.WARD.incr,
    stat("+#% Chance to Block")
  ]);
  function armourProps(ctx) {
    let { item } = ctx, baseInfo = item.uniqueBase ?? item.info;
    if (item.armourAR) {
      let totalQ20 = propAt20Quality(item.armourAR, QUALITY_STATS.ARMOUR, baseInfo.armour?.ar, item);
      ctx.filters.push(propToFilter({
        ref: "Armour: #",
        tradeId: "item.armour",
        roll: totalQ20.roll,
        sources: totalQ20.sources,
        disabled: !isSingleAttrArmour(item)
      }, ctx));
    }
    if (item.armourEV) {
      let totalQ20 = propAt20Quality(item.armourEV, QUALITY_STATS.EVASION, baseInfo.armour?.ev, item);
      ctx.filters.push(propToFilter({
        ref: "Evasion Rating: #",
        tradeId: "item.evasion_rating",
        roll: totalQ20.roll,
        sources: totalQ20.sources,
        disabled: !isSingleAttrArmour(item)
      }, ctx));
    }
    if (item.armourES) {
      let totalQ20 = propAt20Quality(item.armourES, QUALITY_STATS.ENERGY_SHIELD, baseInfo.armour?.es, item);
      ctx.filters.push(propToFilter({
        ref: "Energy Shield: #",
        tradeId: "item.energy_shield",
        roll: totalQ20.roll,
        sources: totalQ20.sources,
        disabled: !isSingleAttrArmour(item)
      }, ctx));
    }
    if (item.armourWARD) {
      let totalQ20 = propAt20Quality(item.armourWARD, QUALITY_STATS.WARD, baseInfo.armour?.ward, item);
      ctx.filters.push(propToFilter({
        ref: "Ward: #",
        tradeId: "item.ward",
        roll: totalQ20.roll,
        sources: totalQ20.sources,
        disabled: !isSingleAttrArmour(item)
      }, ctx));
    }
    if (item.armourBLOCK) {
      let block = calcPropBounds(item.armourBLOCK, { flat: ["+#% Chance to Block"], incr: [] }, item);
      ctx.filters.push(propToFilter({
        ref: "Block: #%",
        tradeId: "item.block",
        roll: block.roll,
        sources: block.sources,
        disabled: !0
      }, ctx));
    }
    (item.armourAR || item.armourEV || item.armourES || item.armourWARD || item.armourBLOCK) && removeUsedStats(ctx, ARMOUR_STATS);
  }
  var WEAPON_STATS = /* @__PURE__ */ new Set([
    ...QUALITY_STATS.PHYSICAL_DAMAGE.flat,
    ...QUALITY_STATS.PHYSICAL_DAMAGE.incr,
    stat("#% increased Attack Speed"),
    stat("#% increased Critical Strike Chance"),
    // stat('Adds # to # Chaos Damage'),
    stat("Adds # to # Lightning Damage"),
    stat("Adds # to # Cold Damage"),
    stat("Adds # to # Fire Damage")
  ]);
  function weaponProps(ctx) {
    let { item } = ctx, attackSpeed = calcPropBounds(item.weaponAS ?? 0, { incr: ["#% increased Attack Speed"], flat: [] }, item), physQ20 = propAt20Quality(item.weaponPHYSICAL ?? 0, QUALITY_STATS.PHYSICAL_DAMAGE, void 0, item), pdpsQ20 = {
      value: physQ20.roll.value * attackSpeed.roll.value,
      min: physQ20.roll.min * attackSpeed.roll.min,
      max: physQ20.roll.max * attackSpeed.roll.max
    }, eleDmg = calcPropBounds(item.weaponELEMENTAL ?? 0, {
      flat: ["Adds # to # Lightning Damage", "Adds # to # Cold Damage", "Adds # to # Fire Damage"],
      incr: []
    }, item), edps = {
      value: eleDmg.roll.value * attackSpeed.roll.value,
      min: eleDmg.roll.min * attackSpeed.roll.min,
      max: eleDmg.roll.max * attackSpeed.roll.max
    }, dps = {
      value: pdpsQ20.value + edps.value,
      min: pdpsQ20.min + edps.min,
      max: pdpsQ20.max + edps.max
    };
    if (item.weaponELEMENTAL && (item.weaponPHYSICAL && ctx.filters.push(propToFilter({
      ref: "Total DPS: #",
      tradeId: "item.total_dps",
      roll: dps,
      sources: [],
      disabled: !1
    }, ctx)), ctx.filters.push(propToFilter({
      ref: "Elemental DPS: #",
      tradeId: "item.elemental_dps",
      roll: edps,
      sources: [],
      disabled: edps.value / dps.value < 0.67,
      hidden: edps.value / dps.value < 0.67 ? "filters.hide_ele_dps" : void 0
    }, ctx))), item.weaponPHYSICAL && ctx.filters.push(propToFilter({
      ref: "Physical DPS: #",
      tradeId: "item.physical_dps",
      roll: pdpsQ20,
      sources: [],
      disabled: !isPdpsImportant(item) || pdpsQ20.value / dps.value < 0.67,
      hidden: pdpsQ20.value / dps.value < 0.67 ? "filters.hide_phys_dps" : void 0
    }, ctx)), ctx.filters.push(propToFilter({
      ref: "Attacks per Second: #",
      tradeId: "item.aps",
      roll: attackSpeed.roll,
      sources: attackSpeed.sources,
      dp: !0,
      disabled: !0
    }, ctx)), item.weaponCRIT) {
      let critChance = calcPropBounds(item.weaponCRIT, { incr: ["#% increased Critical Strike Chance"], flat: [] }, item);
      ctx.filters.push(propToFilter({
        ref: "Critical Strike Chance: #%",
        tradeId: "item.crit",
        roll: critChance.roll,
        sources: critChance.sources,
        dp: !0,
        disabled: !0
      }, ctx));
    }
    (item.weaponAS || item.weaponCRIT || item.weaponELEMENTAL || item.weaponPHYSICAL) && removeUsedStats(ctx, WEAPON_STATS);
  }
  function removeUsedStats(ctx, stats) {
    ctx.statsByType = ctx.statsByType.filter((m) => !stats.has(m.stat.ref));
  }
  function isSingleAttrArmour(item) {
    return [
      item.armourAR,
      item.armourEV,
      item.armourES,
      item.armourWARD
    ].filter((value) => value != null).length === 1;
  }
  function isPdpsImportant(item) {
    switch (item.category) {
      case "One-Handed Axe" /* OneHandedAxe */:
      case "Two-Handed Axe" /* TwoHandedAxe */:
      case "One-Handed Sword" /* OneHandedSword */:
      case "Two-Handed Sword" /* TwoHandedSword */:
      case "Bow" /* Bow */:
      case "Warstaff" /* Warstaff */:
        return !0;
      default:
        return !1;
    }
  }
  function propToFilter(opts, ctx) {
    let stat2 = {
      ref: opts.ref,
      matchers: [{ string: opts.ref }],
      trade: { ids: { pseudo: [opts.tradeId] } },
      better: 1 /* PositiveRoll */
    }, filter = noSourcePseudoToFilter({
      pseudo: stat2,
      roll: opts.roll,
      dp: opts.dp,
      disabled: opts.disabled,
      hidden: opts.hidden
    }, ctx);
    return filter.tag = "property" /* Property */, filter.sources = opts.sources, filter;
  }
  function noSourcePseudoToFilter(opts, ctx) {
    let filter = calculatedStatToFilter({
      stat: opts.pseudo,
      type: "pseudo" /* Pseudo */,
      sources: [{
        modifier: {
          info: { type: "pseudo" /* Pseudo */, tags: [] },
          stats: []
        },
        stat: {
          stat: opts.pseudo,
          translation: opts.pseudo.matchers[0],
          roll: opts.roll ? {
            dp: opts.dp ?? !1,
            unscalable: !1,
            ...opts.roll
          } : void 0
        },
        contributes: opts.roll
      }]
    }, ctx.searchInRange, ctx.item);
    return filter.sources = [], opts.disabled != null && (filter.disabled = opts.disabled), opts.hidden != null && (filter.hidden = opts.hidden), filter;
  }

  // poe1/src/web/price-check/filters/pseudo/mercenary.ts
  var BUILD_RULES = [{
    build: "Kineticist",
    badSkills: [
      stat("Kinetic Bolt")
    ]
  }, {
    build: "Manyshot",
    badSkills: [
      stat("Icicle Rain")
    ]
  }, {
    build: "Combatant",
    badSkills: [
      stat("Wild Strike"),
      stat("Spectral Helix")
    ]
  }];
  function createMercenaryFilters(item) {
    let out = [], rules = BUILD_RULES.find((rule) => rule.build === item.mercenaryBuild.refName), mercenaryBuild = item.mercenaryBuild.mercenaryBuild;
    for (let [skill, ...supports] of item.mercenarySkills) {
      let rawSupports = supports;
      supports = rawSupports.filter((support) => !support.stat.mercenary.syntheticFamily || support.stat.mercenary.tier === 3);
      let skillType = mercenaryBuild.skills.find((buildSkill) => buildSkill.name === skill.stat.ref)?.type ?? "secondary", skillFilter = skillToFilter({
        stat: skill.stat,
        type: skillType,
        disabled: !0,
        badSkills: rules?.badSkills
      });
      if (!supports.length) {
        skillType === "primary" && !rawSupports.length && (skillFilter.hidden = "filters.mercenary_primary_no_support"), out.push(skillFilter);
        continue;
      }
      let filterGroup = {
        group: "mercenary",
        expanded: !1,
        meta: skillFilter,
        stats: []
      };
      supports.sort((a, b) => (b.stat.mercenary.tier & 3) - (a.stat.mercenary.tier & 3));
      let possibleSupports = (skill.stat.mercenary.supports ?? []).map((familyName) => {
        let familyStat = findGemByRef(familyName);
        return familyStat.modFamily ? familyStat.modFamily.map((name) => findGemByRef(name)) : [familyStat];
      });
      if (supports.length === 5 && possibleSupports.length) {
        let tier3Count = supports.filter((support) => support.stat.mercenary.tier >= 3).length;
        filterGroup.stats.push(propToFilter({
          ref: "6-Link",
          tradeId: "item.mercenary_6link",
          roll: { min: 0, max: 5, value: tier3Count },
          sources: possibleSupports.map((family) => encodeFamilyToSource(family)),
          disabled: !0
        }, { filters: [], groups: [], item, searchInRange: 0, statsByType: [] }));
      }
      for (let support of supports) {
        let tier = support.stat.mercenary.tier, tradeId;
        if (!support.stat.modFamily || tier === 3)
          tradeId = support.stat.trade.ids.pseudo;
        else {
          tradeId = [];
          for (let ref of support.stat.modFamily) {
            let familyStat = findGemByRef(ref);
            familyStat.mercenary.tier >= tier && tradeId.push(...familyStat.trade.ids.pseudo);
          }
        }
        let canonStat = support.stat;
        support.stat.mercenary.canonical && (canonStat = findGemByRef(support.stat.mercenary.canonical)), filterGroup.stats.push({
          tradeId,
          statRef: canonStat.ref,
          text: canonStat.matchers[0].string,
          tag: "mercenary-support" /* MercenarySupport */,
          mercenary: { tier },
          sources: [],
          option: { value: 1 /* Required */ },
          disabled: !0
        });
      }
      if (supports.length === 5 && possibleSupports.length)
        for (let family of possibleSupports) {
          if (family[0].mercenary.canonical ? rawSupports.some((support) => support.stat.mercenary.canonical === family[0].mercenary.canonical) : rawSupports.some((support) => support.stat.ref === family[0].ref)) continue;
          let canonStat = family[0];
          family[0].mercenary.canonical && (canonStat = family.find((support) => support.ref === family[0].mercenary.canonical)), filterGroup.stats.push({
            tradeId: family.flatMap((support) => support.trade.ids.pseudo),
            statRef: canonStat.ref,
            text: canonStat.matchers[0].string,
            tag: "mercenary-support" /* MercenarySupport */,
            sources: [],
            not: !0,
            disabled: !0
          });
        }
      out.push(filterGroup);
    }
    let notGroup = {
      group: "not",
      expanded: !1,
      meta: metaNotFilter({ disabled: !0 }),
      stats: []
    };
    out.push(notGroup);
    for (let buildSkill of mercenaryBuild.skills) {
      if (item.mercenarySkills.some((group) => group[0].stat.ref === buildSkill.name)) continue;
      let filter = skillToFilter({
        stat: findGemByRef(buildSkill.name),
        type: buildSkill.type,
        disabled: !0,
        badSkills: rules?.badSkills
      });
      filter.tag === "brick" /* Brick */ && (filter.disabled = !1), notGroup.stats.push(filter);
    }
    return notGroup.stats.some((stat2) => !stat2.disabled) && (notGroup.meta.disabled = !1), out;
  }
  function findGemByRef(name) {
    return findAndResolveByRef(name, "pseudo" /* Pseudo */, "Mercenary Warrant" /* MercenaryWarrant */);
  }
  function encodeFamilyToSource(family) {
    return {
      modifier: {
        info: void 0,
        stats: family.map((stat2) => ({ stat: stat2, translation: void 0 }))
      },
      stat: void 0
    };
  }
  function decodeFamilyFromSource(source2) {
    return source2.modifier.stats.map((stat2) => stat2.stat);
  }
  function skillToFilter(opts) {
    let filter = {
      tradeId: opts.stat.trade.ids.pseudo,
      statRef: opts.stat.ref,
      text: opts.stat.matchers[0].string,
      tag: opts.type === "primary" ? "mercenary-primary" /* MercenaryPrimary */ : opts.type === "secondary" ? "mercenary-secondary" /* MercenarySecondary */ : "mercenary-utility" /* MercenaryUtility */,
      mercenary: { icon: opts.stat.mercenary.icon },
      sources: [],
      disabled: opts.disabled
    };
    return opts.badSkills?.includes(opts.stat.ref) && (filter.tag = "brick" /* Brick */), filter;
  }

  // poe1/src/web/price-check/trade/display-item.ts
  var FRAME_RARITY = {
    0: "Normal",
    1: "Magic",
    2: "Rare",
    3: "Unique",
    4: "Gem",
    5: "Currency",
    6: "Divination",
    9: "Relic",
    10: "Relic"
  }, MOD_SECTIONS = ["enchant", "implicit", "fractured", "explicit", "crafted", "veiled"], SECTION_COLOR = {
    enchant: 8729 /* Enchant */,
    implicit: 1 /* Augmented */,
    fractured: 8730 /* Fractured */,
    explicit: 1 /* Augmented */,
    crafted: 8734 /* Crafted */,
    veiled: 8735 /* Veiled */
  }, INFLUENCE_TAG = {
    shaper: "Shaper Item",
    elder: "Elder Item",
    crusader: "Crusader Item",
    redeemer: "Redeemer Item",
    hunter: "Hunter Item",
    warlord: "Warlord Item"
  };
  function stripMarkup(text) {
    return text.replace(/\[([^\]|]+)\|?([^\]]*)\]/g, (_, a, b) => b || a);
  }
  function normalizeId(raw) {
    if (raw)
      return raw.startsWith("stat.") ? raw.slice(5) : raw;
  }
  function tierOf(mods) {
    let tiers = (mods ?? []).map((m) => m.tier).filter((t2) => !!t2);
    return tiers.length ? tiers.join(" + ") : void 0;
  }
  function legacyTier(index, mods, hashes) {
    let idx = hashes?.[index]?.[1];
    if (!(!mods?.length || !idx))
      return tierOf(idx.map((i) => mods[i]).filter(Boolean));
  }
  function sectionOfDomain(domain, fallback) {
    return domain && MOD_SECTIONS.includes(domain) ? domain : fallback;
  }
  function parseMods(item) {
    let out = {}, push = (section, l2) => {
      (out[section] ??= []).push(l2);
    }, SOURCES = [
      ["enchantMods", "enchant", "enchant"],
      ["scourgeMods", "enchant", "scourge"],
      ["implicitMods", "implicit", "implicit"],
      ["fracturedMods", "fractured", "fractured"],
      ["explicitMods", "explicit", "explicit"],
      ["craftedMods", "crafted", "crafted"],
      ["veiledMods", "veiled", "veiled"],
      ["crucibleMods", "explicit", "crucible"]
    ];
    for (let [field, defSection, hashKey] of SOURCES) {
      let list = item[field];
      if (!Array.isArray(list)) continue;
      if (list.length === 0) {
        out[defSection] ??= [];
        continue;
      }
      let mods = item.extended?.mods?.[hashKey], hashes = item.extended?.hashes?.[hashKey];
      list.forEach((raw, index) => {
        if (typeof raw == "string")
          push(defSection, {
            text: stripMarkup(raw),
            color: SECTION_COLOR[defSection],
            tier: legacyTier(index, mods, hashes),
            tradeId: normalizeId(hashes?.[index]?.[0] ?? void 0)
          });
        else if (raw && typeof raw.description == "string") {
          let section = sectionOfDomain(raw.domain, defSection);
          push(section, {
            text: stripMarkup(raw.description),
            color: SECTION_COLOR[section],
            tier: tierOf(raw.mods),
            tradeId: normalizeId(raw.hash)
          });
        }
      });
    }
    return out;
  }
  function valuesOf(prop) {
    return (prop.values ?? []).map(([text, color]) => ({ text: stripMarkup(String(text)), color: Number(color) || 0 }));
  }
  function buildNameBlock(item, rarity) {
    let props = item.properties;
    if (props?.length)
      return props.map((p, i) => {
        let name = stripMarkup(p.name ?? ""), values = valuesOf(p);
        if (p.displayMode === 3 && /%\d|\{\d+\}/.test(name)) {
          let segments = [], last = 0;
          for (let m of name.matchAll(/%(\d+)|\{(\d+)\}/g)) {
            m.index > last && segments.push({ text: name.slice(last, m.index), color: 0 /* White */ });
            let v = values[Number(m[1] ?? m[2])];
            v && segments.push({ text: v.text, color: v.color, value: !0 }), last = m.index + m[0].length;
          }
          return last < name.length && segments.push({ text: name.slice(last), color: 0 /* White */ }), { text: segments.map((x) => x.text).join(""), key: "prop", segments, color: 0 /* White */ };
        }
        return values.length ? { text: `${name}: `, key: "prop", values, color: 0 /* White */ } : { text: name, key: i === 0 ? rarity === "Gem" ? "tags" : "class" : "prop", color: 0 /* White */ };
      });
  }
  function socketText(sockets) {
    if (!sockets?.length) return;
    let out = "";
    return sockets.forEach((s2, i) => {
      i > 0 && (out += sockets[i - 1].group === s2.group ? "-" : " "), out += s2.sColour ?? "?";
    }), out;
  }
  function buildItemProps(item) {
    let block = [];
    item.ilvl && block.push({ text: "Item Level: ", key: "ilvl", values: [{ text: String(item.ilvl), color: 0 /* White */ }], color: 0 /* White */ });
    let reqs = item.requirements;
    reqs?.length && block.push({
      text: "Requires ",
      key: "requires",
      color: 0 /* White */,
      values: reqs.map((r) => {
        let v = String(r.values?.[0]?.[0] ?? ""), color = Number(r.values?.[0]?.[1]) || 0, name = stripMarkup(r.name ?? "");
        return { text: r.type === 62 ? `${name} ${v}` : `${v} ${name}`, color };
      })
    });
    let sockets = socketText(item.sockets);
    return sockets && block.push({ text: "Sockets: ", key: "sockets", values: [{ text: sockets, color: 0 /* White */ }], color: 0 /* White */ }), block.length ? block : void 0;
  }
  function buildTags(item) {
    let tag = (text, color = 0 /* White */) => ({ text, key: "tag", color }), tags = [];
    for (let [k, on] of Object.entries(item.influences ?? {}))
      on && INFLUENCE_TAG[k] && tags.push(tag(INFLUENCE_TAG[k]));
    return item.searing && tags.push(tag("Searing Exarch Item")), item.tangled && tags.push(tag("Eater of Worlds Item")), item.fractured && tags.push(tag("Fractured Item", 8730 /* Fractured */)), item.synthesised && tags.push(tag("Synthesised Item")), item.split && tags.push(tag("Split")), item.identified === !1 && tags.push(tag("Unidentified", 2 /* Unmet */)), item.duplicated && tags.push(tag("Mirrored", 1 /* Augmented */)), item.unmodifiable && tags.push(tag("Unmodifiable")), item.corrupted && tags.push(tag("Corrupted", 2 /* Unmet */)), tags;
  }
  function parseFetchItem(item) {
    if (!item || typeof item != "object") return;
    let title = [];
    item.name && title.push(stripMarkup(item.name)), item.typeLine && title.push(stripMarkup(item.typeLine));
    let rarity = (item.frameType != null ? FRAME_RARITY[item.frameType] : void 0) ?? (item.rarity && Object.values(FRAME_RARITY).includes(item.rarity) ? item.rarity : "Normal"), mods = parseMods(item), influences = Object.entries(item.influences ?? {}).filter(([, on]) => on).map(([k]) => k);
    return {
      title,
      rarity,
      frameType: item.frameType,
      influences,
      nameBlock: buildNameBlock(item, rarity),
      itemProps: buildItemProps(item),
      enchantMods: mods.enchant,
      implicitMods: mods.implicit,
      fracturedMods: mods.fractured,
      explicitMods: mods.explicit,
      craftedMods: mods.crafted,
      veiledMods: mods.veiled,
      itemTags: buildTags(item),
      icon: item.icon ? { url: item.icon, w: item.w ?? 1, h: item.h ?? 1 } : void 0
    };
  }

  // poe1/src/web/price-check/trade/display-zh.ts
  var host;
  var loaded = /* @__PURE__ */ new WeakMap(), ready = /* @__PURE__ */ new WeakMap();
  function* flatStats(records) {
    for (let r of records)
      "stats" in r ? yield* r.stats : yield r;
  }
  function parseNdjson(text) {
    let out = [];
    for (let line of text.split(`
`)) {
      let s2 = line.trim();
      s2 && out.push(JSON.parse(s2));
    }
    return out;
  }
  function buildDisplayZhData(enStatsNdjson, zhStatsNdjson, zhItemsNdjson, extras) {
    return buildDisplayZhDataFrom(
      flatStats(parseNdjson(enStatsNdjson)),
      flatStats(parseNdjson(zhStatsNdjson)),
      parseNdjson(zhItemsNdjson),
      extras
    );
  }
  function buildExtras(extras) {
    let out = {};
    if (extras?.tradeStatsTw) {
      let map = /* @__PURE__ */ new Map(), json = JSON.parse(extras.tradeStatsTw);
      for (let group of json.result ?? [])
        for (let e of group.entries ?? [])
          typeof e.id == "string" && typeof e.text == "string" && !map.has(e.id) && map.set(e.id, e.text);
      out.tradeTextZh = map;
    }
    if (extras?.itemClasses) {
      let json = JSON.parse(extras.itemClasses), classes = /* @__PURE__ */ new Map(), add = (key, zh) => {
        let set = classes.get(key);
        set || classes.set(key, set = /* @__PURE__ */ new Set()), set.add(zh);
      };
      for (let c of json.classes ?? [])
        typeof c.zh != "string" || !c.zh || (typeof c.id == "string" && add(c.id, c.zh), typeof c.en == "string" && c.en !== c.id && add(c.en, c.zh));
      out.itemClassZh = classes;
      let byEn = /* @__PURE__ */ new Map(), byId = /* @__PURE__ */ new Map();
      for (let s2 of json.strings ?? []) {
        if (typeof s2.id != "string" || typeof s2.en != "string" || typeof s2.zh != "string" || !s2.zh) continue;
        byId.set(s2.id, s2.zh);
        let set = byEn.get(s2.en);
        set || byEn.set(s2.en, set = /* @__PURE__ */ new Set()), set.add(s2.zh);
      }
      out.stringZh = new Map([...byEn].filter(([, set]) => set.size === 1).map(([en, set]) => [en, [...set][0]]));
      let label = byId.get("ItemRequirementsLabel"), level = byId.get("Level"), str2 = byId.get("StrengthShort"), dex = byId.get("DexterityShort"), int2 = byId.get("IntelligenceShort");
      label && level && str2 && dex && int2 && (out.requiresZh = { label, level, attrs: { 63: str2, 64: dex, 65: int2 } });
    }
    return out;
  }
  function buildDisplayZhDataFrom(enStats, zhStats, zhItems, extras) {
    let enByRef = /* @__PURE__ */ new Map();
    for (let s2 of enStats)
      enByRef.has(s2.ref) || enByRef.set(s2.ref, s2);
    let statsByTradeId = /* @__PURE__ */ new Map(), statsByHash = /* @__PURE__ */ new Map(), push = (map, key, pair) => {
      let list = map.get(key);
      list ? list.includes(pair) || list.push(pair) : map.set(key, [pair]);
    };
    for (let zh of zhStats) {
      let en = enByRef.get(zh.ref);
      if (!en) continue;
      let pair = { en, zh };
      for (let ids of Object.values(zh.trade?.ids ?? {}))
        for (let id of ids) {
          push(statsByTradeId, id, pair);
          let dot = id.indexOf(".");
          dot !== -1 && push(statsByHash, id.slice(dot + 1), pair);
        }
    }
    let itemNames = /* @__PURE__ */ new Map();
    for (let r of zhItems) {
      let key = `${r.namespace}::${r.refName}`, set = itemNames.get(key);
      set || itemNames.set(key, set = /* @__PURE__ */ new Set()), set.add(r.name);
    }
    return { statsByTradeId, statsByHash, itemNames, ...buildExtras(extras) };
  }
  var STAT_LINE_KEY = '"ref":', ITEM_LINE_KEY = '"namespace":';
  async function loadExtras(ds) {
    let soft = async (rel) => {
      try {
        return await ds.text(rel);
      } catch (e) {
        console.error(`[trade] 懸停浮窗繁中補充資料 ${rel} 載入失敗,該部分維持英文:`, e);
        return;
      }
    }, [tradeStatsTw, itemClasses] = await Promise.all([soft("trade/tw/stats.json"), soft("item-classes/item-classes.json")]);
    return { tradeStatsTw, itemClasses };
  }
  function loadDisplayZhData(ds) {
    let have = ready.get(ds);
    if (have) return Promise.resolve(have);
    let p = loaded.get(ds);
    if (!p) {
      let mem = ACTIVE_LANG, statsIt = STATS_ITERATOR, itemsIt = ITEMS_ITERATOR, parsedStats = async (rel) => [...flatStats(parseNdjson(await ds.text(rel)))];
      p = (async () => {
        let extras = await loadExtras(ds);
        if (mem === "cmn-Hant") {
          let en2 = await parsedStats("en/stats.ndjson");
          return buildDisplayZhDataFrom(en2, statsIt(STAT_LINE_KEY), itemsIt(ITEM_LINE_KEY), extras);
        }
        if (mem === "en") {
          let [zh2, items2] = await Promise.all([
            parsedStats("cmn-Hant/stats.ndjson"),
            ds.text("cmn-Hant/items.ndjson").then((t2) => parseNdjson(t2))
          ]);
          return buildDisplayZhDataFrom(statsIt(STAT_LINE_KEY), zh2, items2, extras);
        }
        let [en, zh, items] = await Promise.all([
          ds.text("en/stats.ndjson"),
          ds.text("cmn-Hant/stats.ndjson"),
          ds.text("cmn-Hant/items.ndjson")
        ]);
        return buildDisplayZhData(en, zh, items, extras);
      })().then((d) => (ready.set(ds, d), d)), p.catch(() => loaded.delete(ds)), loaded.set(ds, p);
    }
    return p;
  }
  function hostSource() {
    try {
      return host?.source();
    } catch {
      return;
    }
  }
  function wantsZh(realm) {
    if (!host) return !1;
    let opts = host.options();
    return realm === "intl" && opts.uiLanguage === "cmn-Hant" && opts.itemHoverTooltip !== "off";
  }
  var NUM = String.raw`(\d+(?:\.\d+)?)`, SIGNED_NUM = String.raw`([+-]?\d+(?:\.\d+)?)`;
  function normalizeText(s2) {
    return s2.replace(/[ \t]*\n[ \t]*/g, `
`).trim();
  }
  function escapeRe(s2) {
    return s2.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  }
  function parseTemplate(tpl) {
    let parts = normalizeText(tpl).split("#"), signs = parts.slice(0, -1).map((p) => {
      let last = p.slice(-1);
      return last === "+" || last === "-" ? last : void 0;
    });
    return { parts, signs };
  }
  var templateCache = /* @__PURE__ */ new WeakMap();
  function templateOf(m) {
    let t2 = templateCache.get(m);
    return t2 || (t2 = parseTemplate(m.string), templateCache.set(m, t2)), t2;
  }
  function matchTemplate(line, tpl) {
    if (!tpl.re) {
      let re = "^" + escapeRe(tpl.parts[0]);
      for (let k = 1; k < tpl.parts.length; k += 1)
        re += (tpl.signs[k - 1] ? NUM : SIGNED_NUM) + escapeRe(tpl.parts[k]);
      tpl.re = new RegExp(re + "$");
    }
    let m = tpl.re.exec(line);
    if (m)
      return m.slice(1).map((v, k) => tpl.signs[k] ? tpl.signs[k] + v : v);
  }
  function fillTemplate(tpl, values) {
    if (values.length !== tpl.parts.length - 1) return;
    let out = tpl.parts[0];
    for (let k = 0; k < values.length; k += 1) {
      let v = values[k], literal = tpl.signs[k];
      if (literal) {
        let own = /^[+-]/.exec(v)?.[0];
        if (own && own !== literal) return;
        if (own) v = v.slice(1);
        else if (literal === "-") return;
      }
      out += v + tpl.parts[k + 1];
    }
    return out;
  }
  function candidatesForPair(line, pair) {
    let out = /* @__PURE__ */ new Set(), valueSets = [], enMatched = !1;
    for (let enM of pair.en.matchers) {
      let values = matchTemplate(line, templateOf(enM));
      if (!values) continue;
      enMatched = !0;
      let enHasValue = enM.value != null;
      if (enHasValue && values.length === 1 && Number(values[0]) !== enM.value) continue;
      let sameKey = (m) => !!m.negate == !!enM.negate && m.value === enM.value, zhMatchers = pair.zh.matchers.filter(sameKey), zhValues = values;
      !zhMatchers.length && enHasValue && !pair.zh.trade?.option && values.length <= 1 && (zhMatchers = pair.zh.matchers.filter((m) => !!m.negate == !!enM.negate && m.value == null && templateOf(m).parts.length === 2), zhValues = values.length ? values : [String(enM.value)]);
      let current = zhMatchers.filter((m) => !m.superseded);
      current.length && (zhMatchers = current), zhMatchers.length && valueSets.push(zhValues);
      for (let zhM of zhMatchers) {
        let filled = fillTemplate(templateOf(zhM), zhValues);
        filled != null && out.add(filled);
      }
    }
    return { out, enMatched, valueSets };
  }
  var tradeTplCache = /* @__PURE__ */ new Map();
  function pickByTradeText(results, valueSets, fullIds, data) {
    if (!data.tradeTextZh) return;
    let text = fullIds.map((id) => data.tradeTextZh.get(id)).find((t2) => t2 != null);
    if (text == null) return;
    let tpl = tradeTplCache.get(text);
    tpl || tradeTplCache.set(text, tpl = parseTemplate(text));
    let picks = /* @__PURE__ */ new Set();
    for (let values of valueSets) {
      let filled = fillTemplate(tpl, values);
      filled != null && results.has(filled) && picks.add(filled);
    }
    return picks.size === 1 ? [...picks][0] : void 0;
  }
  function idKeys(rawId) {
    let id = rawId.startsWith("stat.") ? rawId.slice(5) : rawId, full = [id], bar = id.indexOf("|");
    bar !== -1 && (id = id.slice(0, bar), full.push(id));
    let dot = id.indexOf(".");
    return { full, hash: dot !== -1 ? [id.slice(dot + 1)] : [] };
  }
  function translateModLine(enLine, rawId, data) {
    if (!rawId) return { zh: void 0, reason: "no-id" };
    let keys = idKeys(rawId), pairs;
    for (let k of keys.full)
      if (pairs = data.statsByTradeId.get(k), pairs) break;
    if (!pairs) {
      for (let k of keys.hash)
        if (pairs = data.statsByHash.get(k), pairs) break;
    }
    if (!pairs?.length) return { zh: void 0, reason: "unknown-id" };
    let line = normalizeText(enLine), enMatched = !1, results = /* @__PURE__ */ new Set(), valueSets = [];
    for (let pair of pairs) {
      let cand = candidatesForPair(line, pair);
      cand.enMatched && (enMatched = !0);
      for (let c of cand.out) results.add(c);
      valueSets.push(...cand.valueSets);
    }
    if (!enMatched) return { zh: void 0, reason: "no-en-match" };
    if (results.size === 0) return { zh: void 0, reason: "no-zh-variant" };
    if (results.size > 1) {
      let picked = pickByTradeText(results, valueSets, keys.full, data);
      return picked != null ? { zh: picked, reason: "ok" } : { zh: void 0, reason: "ambiguous" };
    }
    return { zh: [...results][0], reason: "ok" };
  }
  function uniqueName(data, keys) {
    let names = /* @__PURE__ */ new Set();
    for (let k of keys) for (let n2 of data.itemNames.get(k) ?? []) names.add(n2);
    return names.size === 1 ? [...names][0] : void 0;
  }
  function translateTitle(display, item, data) {
    return display.title.map((t2, i) => i === 0 && item.name && t2 === item.name ? display.rarity === "Unique" ? uniqueName(data, [`UNIQUE::${t2}`]) ?? t2 : t2 : item.typeLine && t2 === item.typeLine ? item.baseType && item.baseType !== item.typeLine ? t2 : uniqueName(data, [`ITEM::${t2}`, `GEM::${t2}`, `DIVINATION_CARD::${t2}`]) ?? t2 : t2);
  }
  function translateLabel(text, data) {
    let m = /^(.*?)(: )?$/.exec(text), name = m?.[1] ?? text, zh = data.stringZh?.get(name);
    return zh ? zh + (m?.[2] ?? "") : text;
  }
  function translateClass(name, data) {
    let set = data.itemClassZh?.get(name) ?? data.itemClassZh?.get(`${name}s`);
    return set?.size === 1 ? [...set][0] : name;
  }
  function translateRequires(l2, item, data) {
    let words = data.requiresZh, reqs = item.requirements;
    if (!words || !reqs?.length || reqs.length !== (l2.values?.length ?? 0)) return l2;
    let values = [];
    for (let [i, r] of reqs.entries()) {
      let v = r.values?.[0]?.[0];
      if (v == null) return l2;
      if (r.type === 62) values.push({ ...l2.values[i], text: `${words.level} ${v}` });
      else {
        let w = r.type != null ? words.attrs[r.type] : void 0;
        if (!w) return l2;
        values.push({ ...l2.values[i], text: `${v} ${w}` });
      }
    }
    return { ...l2, text: `${words.label} `, values };
  }
  function translateInfoLine(l2, item, data) {
    switch (l2.key) {
      case "class":
        return { ...l2, text: translateClass(l2.text, data) };
      case "prop":
        return l2.segments ? l2 : { ...l2, text: translateLabel(l2.text, data) };
      case "ilvl":
      case "sockets":
      case "tag":
        return { ...l2, text: translateLabel(l2.text, data) };
      case "requires":
        return translateRequires(l2, item, data);
      default:
        return l2;
    }
  }
  function translateDisplayItem(display, item, data) {
    let lines = [], info = (list) => list?.map((l2) => translateInfoLine(l2, item, data)), out = {
      ...display,
      title: translateTitle(display, item, data),
      nameBlock: info(display.nameBlock),
      itemProps: info(display.itemProps),
      itemTags: info(display.itemTags)
    };
    for (let type of MOD_SECTIONS) {
      if (type === "veiled") continue;
      let key = `${type}Mods`, shown = display[key];
      shown?.length && (out[key] = shown.map((dl, index) => {
        let { zh, reason } = translateModLine(dl.text, dl.tradeId, data);
        return lines.push({ type, index, tradeId: dl.tradeId, en: dl.text, zh, reason }), zh != null ? { ...dl, text: zh } : dl;
      }));
    }
    return { display: out, lines };
  }
  function displayZhFor(realm) {
    if (!wantsZh(realm)) return;
    let ds = hostSource();
    if (!ds) return;
    let data = ready.get(ds);
    if (!data) {
      loadDisplayZhData(ds).catch((e) => {
        console.error("[trade] PoE1 懸停浮窗繁中資料載入失敗,維持英文(下次查價再試):", e);
      });
      return;
    }
    return (display, item) => translateDisplayItem(display, item, data).display;
  }

  // poe1/src/web/price-check/filters/mechanism-toggle.ts
  var MECHANISMS = [
    ["fractured", "fractured" /* Fractured */],
    ["crafted", "crafted" /* Crafted */]
  ], RANDOM_SOURCE_TYPES = /* @__PURE__ */ new Set([
    "explicit" /* Explicit */,
    "fractured" /* Fractured */,
    "crafted" /* Crafted */
  ]), EXCLUDED_CATEGORIES = /* @__PURE__ */ new Set([
    "Map" /* Map */,
    "Chart" /* Chart */,
    "Invitation" /* Invitation */,
    "Expedition Logbook" /* ExpeditionLogbook */
  ]);
  function itemAllowsMechanism(item) {
    return (item.rarity === "Magic" /* Magic */ || item.rarity === "Rare" /* Rare */) && !EXCLUDED_CATEGORIES.has(item.category);
  }
  function markMechanismEligibility(stats, item) {
    if (!itemAllowsMechanism(item))
      for (let f of stats)
        if (f.group)
          for (let s2 of f.stats) s2.noMechanism = !0;
        else
          f.noMechanism = !0;
  }
  var EXCLUDABLE = [
    ["fractured", "fractured" /* Fractured */],
    ["crafted", "crafted" /* Crafted */]
  ];
  function excludableSource(filter) {
    return EXCLUDABLE.find(([, type]) => filter.sources.every((s2) => s2.modifier.info.type === type))?.[0];
  }
  function sameIds(a, b) {
    return a.length === b.length && a.every((id, i) => id === b[i]);
  }
  function mechanismIds(filter, item) {
    if (filter.noMechanism || item != null && !itemAllowsMechanism(item) || filter.tag === "pseudo" /* Pseudo */ || filter.tag === "property" /* Property */ || !filter.sources?.length || !filter.sources.every((s2) => RANDOM_SOURCE_TYPES.has(s2.modifier.info.type))) return null;
    let ids = filter.sources[0].stat.stat.trade.ids, base = ids.explicit;
    if (!base?.length) return null;
    let out = /* @__PURE__ */ new Map([["normal", base]]);
    for (let [mode, type] of MECHANISMS) {
      let mIds = ids[type];
      mIds?.length && out.set(mode, mIds);
    }
    if (out.size < 2) return null;
    let src = excludableSource(filter);
    return src && out.has(src) ? new Map([["any", base], ...out]) : [...out.values()].some((v) => sameIds(filter.tradeId, v)) ? out : null;
  }
  function mechanismMode(filter) {
    let ids = mechanismIds(filter);
    if (!ids) return "normal";
    for (let [mode, v] of ids)
      if (sameIds(filter.tradeId, v))
        return mode === "any" ? filter.mechanismExclude ? "normal" : "any" : mode;
    return "normal";
  }
  function mechanismNotIds(stats) {
    let sent = new Set(stats.filter((s2) => !s2.disabled).flatMap((s2) => s2.tradeId)), out = /* @__PURE__ */ new Set();
    for (let stat2 of stats) {
      if (stat2.disabled) continue;
      let ids = mechanismIds(stat2);
      if (!ids || mechanismMode(stat2) !== "normal") continue;
      let src = excludableSource(stat2), own = src && ids.get(src);
      if (own)
        for (let id of own) sent.has(id) || out.add(id);
    }
    return [...out];
  }

  // poe1/src/web/price-check/trade/pathofexile-trade.ts
  var CATEGORY_TO_TRADE_ID = /* @__PURE__ */ new Map([
    ["Map" /* Map */, "map"],
    ["Abyss Jewel" /* AbyssJewel */, "jewel.abyss"],
    ["Amulet" /* Amulet */, "accessory.amulet"],
    ["Belt" /* Belt */, "accessory.belt"],
    ["Body Armour" /* BodyArmour */, "armour.chest"],
    ["Boots" /* Boots */, "armour.boots"],
    ["Bow" /* Bow */, "weapon.bow"],
    ["Claw" /* Claw */, "weapon.claw"],
    ["Dagger" /* Dagger */, "weapon.dagger"],
    ["Fishing Rod" /* FishingRod */, "weapon.rod"],
    ["Flask" /* Flask */, "flask"],
    ["Gloves" /* Gloves */, "armour.gloves"],
    ["Helmet" /* Helmet */, "armour.helmet"],
    ["Jewel" /* Jewel */, "jewel"],
    ["One-Handed Axe" /* OneHandedAxe */, "weapon.oneaxe"],
    ["One-Handed Mace" /* OneHandedMace */, "weapon.onemace"],
    ["One-Handed Sword" /* OneHandedSword */, "weapon.onesword"],
    ["Quiver" /* Quiver */, "armour.quiver"],
    ["Ring" /* Ring */, "accessory.ring"],
    ["Rune Dagger" /* RuneDagger */, "weapon.runedagger"],
    ["Sceptre" /* Sceptre */, "weapon.sceptre"],
    ["Shield" /* Shield */, "armour.shield"],
    ["Staff" /* Staff */, "weapon.staff"],
    ["Two-Handed Axe" /* TwoHandedAxe */, "weapon.twoaxe"],
    ["Two-Handed Mace" /* TwoHandedMace */, "weapon.twomace"],
    ["Two-Handed Sword" /* TwoHandedSword */, "weapon.twosword"],
    ["Wand" /* Wand */, "weapon.wand"],
    ["Warstaff" /* Warstaff */, "weapon.warstaff"],
    ["Cluster Jewel" /* ClusterJewel */, "jewel.cluster"],
    ["Heist Blueprint" /* HeistBlueprint */, "heistmission.blueprint"],
    ["Heist Contract" /* HeistContract */, "heistmission.contract"],
    ["Heist Tool" /* HeistTool */, "heistequipment.heisttool"],
    ["Heist Brooch" /* HeistBrooch */, "heistequipment.heistreward"],
    ["Heist Gear" /* HeistGear */, "heistequipment.heistweapon"],
    ["Heist Cloak" /* HeistCloak */, "heistequipment.heistutility"],
    ["Trinket" /* Trinket */, "accessory.trinket"],
    ["Sanctum Relic" /* SanctumRelic */, "sanctum.relic"],
    ["Tincture" /* Tincture */, "tincture"],
    ["Charm" /* Charm */, "azmeri.charm"],
    ["Idol" /* Idol */, "idol"],
    ["Graft" /* Graft */, "graft"],
    ["Chart" /* Chart */, "chart"]
  ]), TOTAL_MODS_TEXT = {
    CRAFTED_MODIFIERS: [
      stat("# Crafted Modifiers"),
      stat("# Crafted Prefix Modifiers"),
      stat("# Crafted Suffix Modifiers")
    ],
    EMPTY_MODIFIERS: [
      stat("# Empty Modifiers"),
      stat("# Empty Prefix Modifiers"),
      stat("# Empty Suffix Modifiers")
    ],
    TOTAL_MODIFIERS: [
      stat("# Modifiers"),
      stat("# Prefix Modifiers"),
      stat("# Suffix Modifiers")
    ]
  }, INFLUENCE_PSEUDO_TEXT = {
    Shaper: stat("Has Shaper Influence"),
    Crusader: stat("Has Crusader Influence"),
    Hunter: stat("Has Hunter Influence"),
    Elder: stat("Has Elder Influence"),
    Redeemer: stat("Has Redeemer Influence"),
    Warlord: stat("Has Warlord Influence")
  };
  function createTradeRequest(filters, stats) {
    let body = {
      query: {
        status: {
          option: filters.trade.offline ? "any" : filters.trade.merchantOnly ? "securable" : "available"
        },
        stats: [
          { type: "and", filters: [] }
        ],
        filters: {}
      },
      sort: {
        price: "asc"
      }
    }, { query } = body;
    filters.trade.currency && setProperty(query.filters, "trade_filters.filters.price.option", filters.trade.currency), filters.trade.collapseListings === "api" && (filters.trade.offline || !filters.trade.merchantOnly || filters.trade.collapseMerchant) && setProperty(query.filters, "trade_filters.filters.collapse.option", String(!0)), filters.trade.listed && setProperty(query.filters, "trade_filters.filters.indexed.option", filters.trade.listed);
    let activeSearch = filters.searchRelaxed && !filters.searchRelaxed.disabled ? filters.searchRelaxed : filters.searchExact;
    if (activeSearch.sub && !activeSearch.sub.disabled && (activeSearch = activeSearch.sub), activeSearch.nameTrade ? query.name = nameToQuery(activeSearch.nameTrade, activeSearch.discriminatorTrade) : activeSearch.name && (query.name = nameToQuery(activeSearch.name, activeSearch.discriminatorTrade)), activeSearch.baseTypeTrade ? query.type = nameToQuery(activeSearch.baseTypeTrade, activeSearch.discriminatorTrade) : activeSearch.baseType && (query.type = nameToQuery(activeSearch.baseType, activeSearch.discriminatorTrade)), filters.foil && !filters.foil.disabled ? setProperty(query.filters, "type_filters.filters.rarity.option", "uniquefoil") : filters.rarity && setProperty(query.filters, "type_filters.filters.rarity.option", filters.rarity.disabled ? "nonunique" : filters.rarity.value), activeSearch.category) {
      let id = CATEGORY_TO_TRADE_ID.get(activeSearch.category);
      if (id)
        setProperty(query.filters, "type_filters.filters.category.option", id);
      else
        throw new Error(`Invalid category: ${activeSearch.category}`);
    }
    (filters.corrupted?.value === !1 || filters.corrupted?.exact) && setProperty(query.filters, "misc_filters.filters.corrupted.option", String(filters.corrupted.value)), filters.fractured?.value === !1 && setProperty(query.filters, "misc_filters.filters.fractured_item.option", String(!1)), filters.imbuedGem?.disabled && setProperty(query.filters, "misc_filters.filters.gem_imbued.option", String(!1)), filters.split?.disabled && setProperty(query.filters, "misc_filters.filters.split.option", String(!1)), filters.foulborn?.value === !1 && setProperty(query.filters, "misc_filters.filters.foulborn_item.option", String(!1)), filters.vestigial && setProperty(query.filters, "misc_filters.filters.vestigial.option", String(filters.vestigial.value)), filters.mirrored?.disabled && setProperty(query.filters, "misc_filters.filters.mirrored.option", String(!1)), filters.gemLevel && !filters.gemLevel.disabled && setProperty(query.filters, "misc_filters.filters.gem_level.min", filters.gemLevel.value), filters.quality && !filters.quality.disabled && setProperty(query.filters, "misc_filters.filters.quality.min", filters.quality.value), filters.itemLevel && !filters.itemLevel.disabled && (setProperty(query.filters, "misc_filters.filters.ilvl.min", filters.itemLevel.value), filters.itemLevel.max && setProperty(query.filters, "misc_filters.filters.ilvl.max", filters.itemLevel.max)), filters.stackSize && !filters.stackSize.disabled && setProperty(query.filters, "misc_filters.filters.stack_size.min", filters.stackSize.value), filters.linkedSockets && !filters.linkedSockets.disabled && setProperty(query.filters, "socket_filters.filters.links.min", filters.linkedSockets.value), filters.whiteSockets && !filters.whiteSockets.disabled && setProperty(query.filters, "socket_filters.filters.sockets.w", filters.whiteSockets.value), filters.mapTier && !filters.mapTier.disabled && (setProperty(query.filters, "map_filters.filters.map_tier.min", filters.mapTier.value), setProperty(query.filters, "map_filters.filters.map_tier.max", filters.mapTier.value)), filters.mapBlighted && (filters.mapBlighted.value === "Blighted" ? setProperty(query.filters, "map_filters.filters.map_blighted.option", String(!0)) : filters.mapBlighted.value === "Blight-ravaged" ? setProperty(query.filters, "map_filters.filters.map_uberblighted.option", String(!0)) : filters.mapBlighted.value === !1 && (setProperty(query.filters, "map_filters.filters.map_blighted.option", String(!1)), setProperty(query.filters, "map_filters.filters.map_uberblighted.option", String(!1)))), filters.mapCompletionReward && setProperty(query.filters, "map_filters.filters.map_completion_reward.option", filters.mapCompletionReward.nameTrade), filters.unidentified && !filters.unidentified.disabled && setProperty(query.filters, "misc_filters.filters.identified.option", String(!1)), filters.areaLevel && !filters.areaLevel.disabled && (setProperty(query.filters, "map_filters.filters.area_level.min", filters.areaLevel.value), filters.areaLevel.max && setProperty(query.filters, "map_filters.filters.area_level.max", filters.areaLevel.max)), filters.ultimatum && !filters.ultimatum.disabled && (filters.ultimatum.challenge && setProperty(query.filters, "ultimatum_filters.filters.ultimatum_challenge.option", filters.ultimatum.challenge), filters.ultimatum.reward && setProperty(query.filters, "ultimatum_filters.filters.ultimatum_reward.option", filters.ultimatum.reward), filters.ultimatum.sacrifice && setProperty(query.filters, "ultimatum_filters.filters.ultimatum_input.option", filters.ultimatum.sacrifice)), filters.sentinelCharge && !filters.sentinelCharge.disabled && setProperty(query.filters, "sentinel_filters.filters.sentinel_durability.min", filters.sentinelCharge.value);
    for (let stat2 of stats) {
      if (stat2.group || !stat2.tradeId[0].startsWith("item.")) continue;
      if (stat2.tradeId[0] === "item.has_empty_modifier") {
        let TARGET_ID = {
          CRAFTED_MODIFIERS: pseudoStatByRef(TOTAL_MODS_TEXT.CRAFTED_MODIFIERS[stat2.option.value]).trade.ids.pseudo[0],
          EMPTY_MODIFIERS: pseudoStatByRef(TOTAL_MODS_TEXT.EMPTY_MODIFIERS[stat2.option.value]).trade.ids.pseudo[0],
          TOTAL_MODIFIERS: pseudoStatByRef(TOTAL_MODS_TEXT.TOTAL_MODIFIERS[0]).trade.ids.pseudo[0]
        };
        query.stats.push({
          type: "count",
          value: { min: 1, max: 1 },
          disabled: stat2.disabled,
          filters: [
            { id: TARGET_ID.EMPTY_MODIFIERS, value: { min: 1, max: 1 }, disabled: stat2.disabled },
            { id: TARGET_ID.CRAFTED_MODIFIERS, value: { min: 1, max: void 0 }, disabled: stat2.disabled }
          ]
        }), query.stats.push({
          type: "count",
          value: { min: 1, max: 1 },
          disabled: stat2.disabled,
          filters: [
            { id: TARGET_ID.EMPTY_MODIFIERS, value: { min: 1, max: 1 }, disabled: stat2.disabled },
            { id: TARGET_ID.TOTAL_MODIFIERS, value: { min: 6, max: void 0 }, disabled: stat2.disabled }
          ]
        });
      }
      if (stat2.disabled) continue;
      let input = stat2.roll;
      switch (stat2.tradeId[0]) {
        case "item.base_percentile":
          setProperty(query.filters, "armour_filters.filters.base_defence_percentile.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "armour_filters.filters.base_defence_percentile.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.memory_strands":
          setProperty(query.filters, "misc_filters.filters.memory_level.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "misc_filters.filters.memory_level.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.armour":
          setProperty(query.filters, "armour_filters.filters.ar.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "armour_filters.filters.ar.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.evasion_rating":
          setProperty(query.filters, "armour_filters.filters.ev.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "armour_filters.filters.ev.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.energy_shield":
          setProperty(query.filters, "armour_filters.filters.es.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "armour_filters.filters.es.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.ward":
          setProperty(query.filters, "armour_filters.filters.ward.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "armour_filters.filters.ward.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.block":
          setProperty(query.filters, "armour_filters.filters.block.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "armour_filters.filters.block.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.total_dps":
          setProperty(query.filters, "weapon_filters.filters.dps.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "weapon_filters.filters.dps.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.physical_dps":
          setProperty(query.filters, "weapon_filters.filters.pdps.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "weapon_filters.filters.pdps.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.elemental_dps":
          setProperty(query.filters, "weapon_filters.filters.edps.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "weapon_filters.filters.edps.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.crit":
          setProperty(query.filters, "weapon_filters.filters.crit.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "weapon_filters.filters.crit.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.aps":
          setProperty(query.filters, "weapon_filters.filters.aps.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "weapon_filters.filters.aps.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.map_item_quantity":
          setProperty(query.filters, "map_filters.filters.map_iiq.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "map_filters.filters.map_iiq.max", typeof input.max == "number" ? input.max : void 0);
          break;
        // exile-appraiser: 3.30 輿圖掉落物 = 交易站地圖篩選器 map_bonus(Atlas Drops)
        case "item.map_atlas_drops":
          setProperty(query.filters, "map_filters.filters.map_bonus.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "map_filters.filters.map_bonus.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.map_item_rarity":
          setProperty(query.filters, "map_filters.filters.map_iir.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "map_filters.filters.map_iir.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.map_pack_size":
          setProperty(query.filters, "map_filters.filters.map_packsize.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "map_filters.filters.map_packsize.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.heist_job_agility":
          setProperty(query.filters, "heist_filters.filters.heist_agility.min", typeof input.min == "number" ? input.min : 1), setProperty(query.filters, "heist_filters.filters.heist_agility.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.heist_job_bruteforce":
          setProperty(query.filters, "heist_filters.filters.heist_brute_force.min", typeof input.min == "number" ? input.min : 1), setProperty(query.filters, "heist_filters.filters.heist_brute_force.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.heist_job_counterthaumaturgy":
          setProperty(query.filters, "heist_filters.filters.heist_counter_thaumaturgy.min", typeof input.min == "number" ? input.min : 1), setProperty(query.filters, "heist_filters.filters.heist_counter_thaumaturgy.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.heist_job_deception":
          setProperty(query.filters, "heist_filters.filters.heist_deception.min", typeof input.min == "number" ? input.min : 1), setProperty(query.filters, "heist_filters.filters.heist_deception.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.heist_job_demolition":
          setProperty(query.filters, "heist_filters.filters.heist_demolition.min", typeof input.min == "number" ? input.min : 1), setProperty(query.filters, "heist_filters.filters.heist_demolition.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.heist_job_engineering":
          setProperty(query.filters, "heist_filters.filters.heist_engineering.min", typeof input.min == "number" ? input.min : 1), setProperty(query.filters, "heist_filters.filters.heist_engineering.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.heist_job_lockpicking":
          setProperty(query.filters, "heist_filters.filters.heist_lockpicking.min", typeof input.min == "number" ? input.min : 1), setProperty(query.filters, "heist_filters.filters.heist_lockpicking.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.heist_job_perception":
          setProperty(query.filters, "heist_filters.filters.heist_perception.min", typeof input.min == "number" ? input.min : 1), setProperty(query.filters, "heist_filters.filters.heist_perception.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.heist_job_trapdisarmament":
          setProperty(query.filters, "heist_filters.filters.heist_trap_disarmament.min", typeof input.min == "number" ? input.min : 1), setProperty(query.filters, "heist_filters.filters.heist_trap_disarmament.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.heist_target_priceless":
          setProperty(query.filters, "heist_filters.filters.heist_objective_value.option", "priceless");
          break;
        case "item.heist_wings_revealed":
          setProperty(query.filters, "heist_filters.filters.heist_wings.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "heist_filters.filters.heist_wings.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.heist_wings_total":
          setProperty(query.filters, "heist_filters.filters.heist_max_wings.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "heist_filters.filters.heist_max_wings.max", typeof input.max == "number" ? input.max : void 0);
          break;
        case "item.chart_sulphur":
          setProperty(query.filters, "map_filters.filters.chart_sulphur.min", typeof input.min == "number" ? input.min : void 0), setProperty(query.filters, "map_filters.filters.chart_sulphur.max", typeof input.max == "number" ? input.max : void 0);
          break;
      }
    }
    stats = stats.map((stat2) => !stat2.group && stat2.tag === "mercenary-primary" /* MercenaryPrimary */ ? { ...stat2, disabled: !1 } : stat2);
    let realStats = stats.filter((stat2) => !stat2.group && !INTERNAL_TRADE_IDS.includes(stat2.tradeId[0]) && // exile-appraiser: 2026-10-16 被合計吃掉、新列出的原始詞綴列(fromAggregate)未勾選時不送(避免條件數暴增)
    !(stat2.fromAggregate && stat2.disabled)), mechanismNot = mechanismNotIds(realStats.filter((stat2) => !stat2.not));
    if (filters.veiled)
      for (let statRef of filters.veiled.statRefs) {
        let statOrGroup = STAT_BY_REF_V2(statRef), dbStats = "stats" in statOrGroup ? statOrGroup.stats : [statOrGroup];
        realStats.push({
          disabled: filters.veiled.disabled,
          tradeId: dbStats.filter((dbStat) => "veiled" /* Veiled */ in dbStat.trade.ids).map((dbStat) => dbStat.trade.ids.veiled[0])
        });
      }
    if (filters.influences)
      for (let influence of filters.influences)
        realStats.push({
          disabled: influence.disabled,
          tradeId: pseudoStatByRef(INFLUENCE_PSEUDO_TEXT[influence.value]).trade.ids.pseudo
        });
    let qAnd = query.stats[0], qNot = {
      type: "not",
      filters: []
    };
    for (let group of stats)
      if (group.group === "not") {
        if (group.meta.disabled) continue;
        let enabled = group.stats.filter((stat2) => !stat2.disabled);
        if (!enabled.length) continue;
        query.stats.push({
          type: "not",
          disabled: !1,
          filters: enabled.flatMap((stat2) => everyTradeIdToQuery(stat2))
        });
      } else if (group.group === "one")
        query.stats.push({
          type: "count",
          value: { min: 1 },
          disabled: group.meta.disabled || group.stats.every((stat2) => stat2.disabled),
          filters: group.stats.flatMap((stat2) => everyTradeIdToQuery(stat2))
        });
      else if (group.group === "mercenary") {
        let { meta: skill, stats: stats2 } = group;
        skill.tag === "mercenary-primary" /* MercenaryPrimary */ ? appendAndFilter({ ...skill, disabled: !1 }, qAnd, query.stats) : skill.disabled || appendAndFilter(skill, qAnd, query.stats);
        let socketedSupports = stats2.filter((stat2) => !stat2.not && !INTERNAL_TRADE_IDS.includes(stat2.tradeId[0])), enabledOptionalGems = socketedSupports.filter((stat2) => !stat2.disabled && stat2.option.value === 0 /* Optional */), enabledRequiredGems = socketedSupports.filter((stat2) => !stat2.disabled && stat2.option.value === 1 /* Required */), sixLink = stats2.find((stat2) => stat2.tradeId[0] === "item.mercenary_6link"), localNotMode = sixLink !== void 0 && !sixLink.disabled, localNotStats = localNotMode ? stats2.filter((stat2) => stat2.not && !stat2.disabled) : [];
        for (let stat2 of stats2) {
          if (skill.disabled || enabledRequiredGems.length === 5) break;
          if (stat2.not) {
            if (localNotMode) continue;
            stat2.disabled || qNot.filters.push(...everyTradeIdToQuery(stat2));
          } else if (stat2.tradeId[0] === "item.mercenary_6link") {
            if (stat2.disabled) continue;
            let possibleSupports = stat2.sources.map((source2) => decodeFamilyFromSource(source2)).filter((family) => !localNotStats.some(
              (notStat) => notStat.statRef === family[0].mercenary.canonical || notStat.statRef === family[0].ref
            )), tier3Count = typeof stat2.roll?.min == "number" ? Math.min(Math.max(stat2.roll.min, 0), 5) : 0;
            tier3Count < 5 && query.stats.push({
              type: "mercenary",
              disabled: !1,
              ...weightedGroupToQuery({
                allOf: [skill.tradeId],
                someOf: {
                  min: 5,
                  ids: possibleSupports.map((family) => {
                    if (family.length > 2) {
                      let minTier = family[0].mercenary.syntheticFamily ? 3 : 2;
                      family = family.filter((stat3) => stat3.mercenary.tier >= minTier);
                    }
                    return family.flatMap((stat3) => stat3.trade.ids.pseudo);
                  })
                }
              })
            }), tier3Count > 0 && query.stats.push({
              type: "mercenary",
              disabled: !1,
              ...weightedGroupToQuery({
                allOf: [skill.tradeId],
                someOf: {
                  min: tier3Count,
                  ids: possibleSupports.map((family) => family[family.length - 1].trade.ids.pseudo)
                }
              })
            });
          }
        }
        enabledOptionalGems.length >= 2 ? query.stats.push({
          type: "mercenary",
          disabled: !1,
          ...weightedGroupToQuery({
            allOf: [
              skill.tradeId,
              ...enabledRequiredGems.map((stat2) => stat2.tradeId)
            ],
            someOf: {
              min: enabledOptionalGems.length - 1,
              ids: enabledOptionalGems.map((stat2) => stat2.tradeId)
            }
          })
        }) : query.stats.push({
          type: "mercenary",
          value: !skill.disabled && enabledRequiredGems.length ? { min: 1 + enabledRequiredGems.length } : void 0,
          // for a Skill without any checked Support Gems we use a simple AND filter
          disabled: skill.disabled || !enabledRequiredGems.length,
          filters: [
            ...everyTradeIdToQuery(skill),
            ...socketedSupports.flatMap((stat2) => everyTradeIdToQuery({
              ...stat2,
              option: void 0,
              disabled: stat2.option.value === 0 /* Optional */ ? !0 : stat2.disabled
            }))
          ]
        });
      }
    for (let stat2 of realStats)
      stat2.not ? qNot.filters.push(...everyTradeIdToQuery(stat2)) : appendAndFilter(stat2, qAnd, query.stats);
    for (let id of mechanismNot)
      qNot.filters.some((f) => f.id === id) || qNot.filters.push({ id, disabled: !1 });
    return qNot.filters.length && query.stats.push(qNot), body;
  }
  function searchUrl(ctx, leagueId) {
    return `${apiBase(ctx.realm)}/api/trade/search/${encodeURIComponent(leagueId)}`;
  }
  function fetchUrl(ctx, resultIds, queryId) {
    return `${apiBase(ctx.realm)}/api/trade/fetch/${resultIds.join(",")}?query=${queryId}`;
  }
  var KNOWN_IDS_TTL_MS = 360 * 60 * 1e3, KNOWN_IDS_RETRY_MS = 60 * 1e3, knownStatIds = /* @__PURE__ */ new Map();
  function loadKnownStatIds(ctx, now2 = Date.now()) {
    let session2 = tradeSession(ctx.realm), have = knownStatIds.get(ctx.realm);
    if (have && have.owner === session2 && now2 - have.at < (have.failed ? KNOWN_IDS_RETRY_MS : KNOWN_IDS_TTL_MS)) return have.ids;
    let entry = {
      owner: session2,
      at: now2,
      ids: (async () => {
        try {
          let response = await ctx.http(`${apiBase(ctx.realm)}/api/trade/data/stats`, { method: "GET", headers: { Accept: "application/json" } });
          if (!response.ok) return null;
          let data = await response.json(), ids = /* @__PURE__ */ new Set();
          for (let group of data.result ?? []) for (let e of group.entries ?? []) typeof e.id == "string" && ids.add(e.id);
          return ids.size ? ids : null;
        } catch {
          return null;
        }
      })()
    };
    return knownStatIds.set(ctx.realm, entry), entry.ids.then((ids) => {
      ids || (entry.failed = !0);
    }), entry.ids;
  }
  async function dropIdsUnknownToRealm(ctx, body) {
    if (ctx.realm !== "tw" || !body.query.stats.some((g) => g.filters.length)) return body;
    let known = await loadKnownStatIds(ctx);
    if (!known) return body;
    let ok2 = (id) => known.has(id) || known.has(id.split("|")[0]), dropped = [], stats = body.query.stats.flatMap((g, i) => {
      let kept = g.filters.filter((f) => ok2(f.id));
      if (kept.length === g.filters.length) return [g];
      let next = g.type === "and" || g.type === "not" || g.type === "count" && g.value?.min === 1 && g.value.max === void 0 ? kept : [];
      return dropped.push(...g.filters.filter((f) => !next.includes(f)).map((f) => f.id)), next.length || i === 0 && g.type === "and" ? [{ ...g, filters: next }] : [];
    });
    return dropped.length ? (console.warn(`[trade] 台服交易站清單沒有這些 id,已從查詢拿掉:${dropped.join(", ")}`), { ...body, query: { ...body.query, stats } }) : body;
  }
  async function requestTradeResultList(ctx, body, leagueId) {
    body = await dropIdsUnknownToRealm(ctx, body);
    let { limits: RATE_LIMIT_RULES, cache } = tradeSession(ctx.realm), data = cache.get([ctx.realm, body, leagueId]);
    if (!data) {
      preventQueueCreation([
        { count: 1, limiters: RATE_LIMIT_RULES.SEARCH },
        { count: 1, limiters: RATE_LIMIT_RULES.FETCH }
      ]), await RateLimiter.waitMulti(RATE_LIMIT_RULES.SEARCH);
      let response = await ctx.http(searchUrl(ctx, leagueId), {
        method: "POST",
        headers: {
          Accept: "application/json",
          "Content-Type": "application/json"
        },
        body: JSON.stringify(body)
      });
      adjustRateLimits(RATE_LIMIT_RULES.SEARCH, response.headers, ctx.latencySeconds);
      let _data = await response.json();
      if (_data.error)
        throw new Error(_data.error.message);
      data = _data, cache.set([ctx.realm, body, leagueId], data, Cache.deriveTtl(...RATE_LIMIT_RULES.SEARCH, ...RATE_LIMIT_RULES.FETCH));
    }
    return data;
  }
  async function requestResults(ctx, queryId, resultIds) {
    let { limits: RATE_LIMIT_RULES, cache } = tradeSession(ctx.realm), opts = { accountName: ctx.accountName }, data = cache.get([ctx.realm, resultIds]);
    if (!data) {
      await RateLimiter.waitMulti(RATE_LIMIT_RULES.FETCH);
      let response = await ctx.http(fetchUrl(ctx, resultIds, queryId), { headers: { Accept: "application/json" } });
      adjustRateLimits(RATE_LIMIT_RULES.FETCH, response.headers, ctx.latencySeconds);
      let _data = await response.json();
      if (_data.error)
        throw new Error(_data.error.message);
      data = _data.result.filter((res) => res != null), cache.set([ctx.realm, resultIds], data, Cache.deriveTtl(...RATE_LIMIT_RULES.SEARCH, ...RATE_LIMIT_RULES.FETCH));
    }
    let toZh = displayZhFor(ctx.realm);
    return data.map((result) => {
      let displayItem;
      try {
        displayItem = parseFetchItem(result.item), displayItem && toZh && (displayItem = toZh(displayItem, result.item));
      } catch (e) {
        console.error("[trade] 懸停浮窗物品資料解析失敗:", e);
      }
      return {
        id: result.id,
        itemLevel: result.item.properties?.find((prop) => prop.type === 78)?.values[0][0] ?? String(result.item.ilvl),
        stackSize: result.item.stackSize,
        corrupted: result.item.corrupted,
        quality: result.item.properties?.find((prop) => prop.type === 6)?.values[0][0],
        level: result.item.properties?.find((prop) => prop.type === 5)?.values[0][0],
        relativeDate: DateTime.fromISO(result.listing.indexed).toRelative({ style: "short" }) ?? "",
        priceAmount: result.listing.price?.amount ?? 0,
        priceCurrency: result.listing.price?.currency ?? "no price",
        hasNote: result.item.note != null,
        hasFee: result.listing.fee != null,
        isMine: result.listing.account.name === opts.accountName,
        ign: result.listing.account.lastCharacterName,
        accountName: result.listing.account.name,
        accountStatus: result.listing.fee != null ? "online" : result.listing.account.online ? result.listing.account.online.status === "afk" ? "afk" : "online" : "offline",
        displayItem
      };
    });
  }
  function getMinMax(roll, divisor) {
    if (!roll)
      return { min: void 0, max: void 0 };
    let sign = roll.tradeInvert ? -1 : 1, a = typeof roll.min == "number" ? roll.min * sign / divisor : void 0, b = typeof roll.max == "number" ? roll.max * sign / divisor : void 0;
    return roll.tradeInvert ? { min: b, max: a } : { min: a, max: b };
  }
  function weightedGroupToQuery(group) {
    let someOf = group.someOf ?? { min: 0, ids: [] }, allOf = group.allOf ?? [], weight = Math.max(0, someOf.ids.length - someOf.min) + 1, totalMin = someOf.min + allOf.length * weight, flatIds = [];
    for (let familyIds of allOf)
      for (let id of familyIds)
        for (let i = 0; i < weight; i++)
          flatIds.push(id);
    return flatIds.push(...someOf.ids.flatMap((familyIds) => familyIds)), {
      value: { min: totalMin },
      filters: flatIds.map((id) => ({ id }))
    };
  }
  function appendAndFilter(stat2, defaultAndGroup, allGroups) {
    stat2.tradeId.length === 1 ? defaultAndGroup.filters.push(tradeIdToQuery(stat2.tradeId[0], stat2)) : allGroups.push({
      type: "count",
      value: { min: 1 },
      disabled: stat2.disabled,
      filters: everyTradeIdToQuery(stat2)
    });
  }
  function everyTradeIdToQuery(stat2) {
    return stat2.tradeId.map((id) => tradeIdToQuery(id, stat2));
  }
  function tradeIdToQuery(id, stat2) {
    let roll = stat2.roll, divMinMax = id.startsWith("{div_by_100}") ? 100 : 1;
    return (id.startsWith("{empty}") || id.startsWith("{empty_if_100}") && roll?.value === 100) && (roll = void 0), id.startsWith("{") && (id = id.slice(id.indexOf("}") + 1)), {
      id,
      value: {
        ...getMinMax(roll, divMinMax),
        option: stat2.option != null ? stat2.option.value : void 0
      },
      disabled: stat2.disabled
    };
  }
  function nameToQuery(name, discriminator) {
    return discriminator ? {
      discriminator,
      option: name
    } : name;
  }

  // poe1/src/web/price-check/filters/create-item-filters.ts
  function createFilters(item, opts) {
    let filters = createFiltersInner(item, opts);
    return item.info.tradeType && item.info.tradeDisc && (filters.searchExact.baseTypeTrade = item.info.tradeType, filters.searchExact.discriminatorTrade = item.info.tradeDisc), filters;
  }
  function createFiltersInner(item, opts) {
    let filters = {
      searchExact: {},
      trade: {
        offline: !1,
        onlineInLeague: !1,
        merchantOnly: opts.merchantOnly && // these are Divination Cards, and some items at start of league
        // that are on Currency Exchange but was not added to Bulk section of site yet
        !(item.info.exchangeable && !item.info.tradeTag),
        listed: null,
        currency: opts.currency,
        league: opts.league,
        collapseListings: opts.collapseListings,
        collapseMerchant: !1
      }
    };
    if ((!item.info.craftable || CONSUMABLE_CRAFTABLE_ITEM.has(item.category)) && item.rarity !== "Unique" /* Unique */ && (opts.currency || (filters.trade.currency = "chaos_divine"), item.info.refName !== "Mercenary Warrant" && (filters.trade.collapseMerchant = !0)), item.category === "Gem" /* Gem */)
      return createGemFilters(item, filters, opts);
    if (item.category === "Captured Beast" /* CapturedBeast */)
      return filters.searchExact = {
        baseType: item.info.name,
        baseTypeTrade: t(opts, item.info)
      }, filters;
    if ((item.stackSize || tradeTag(item) || item.info.exchangeable) && (filters.stackSize = {
      value: item.stackSize?.value || 1,
      disabled: !(item.stackSize && item.stackSize.value > 1 && opts.activateStockFilter)
    }), item.category === "Invitation" /* Invitation */)
      return filters.searchExact = {
        baseType: item.info.name,
        baseTypeTrade: t(opts, item.info)
      }, filters;
    if (item.category === "Metamorph Sample" /* MetamorphSample */)
      return filters.searchExact = {
        baseType: item.info.name,
        baseTypeTrade: t(opts, item.info)
      }, filters.itemLevel = {
        value: item.itemLevel,
        disabled: !1
      }, filters;
    if (item.info.refName === "Scrying Orb")
      return filters.searchExact = {
        baseType: item.info.name,
        baseTypeTrade: t(opts, item.info),
        sub: {
          baseType: item.mapArea.name,
          baseTypeTrade: item.mapArea.tradeDisc,
          discriminatorTrade: item.info.tradeDisc,
          disabled: !1
        }
      }, filters;
    if (item.category === "Divination Card" /* DivinationCard */ || item.category === "Currency" /* Currency */ || item.info.refName === "Charged Compass") {
      if (filters.searchExact = {
        baseType: item.info.name,
        baseTypeTrade: t(opts, item.info)
      }, item.info.refName === "Chronicle of Atzoatl")
        filters.areaLevel = {
          value: floorToBracket(item.areaLevel, [1, 68, 73, 75, 78, 80]),
          disabled: !1
        };
      else if (item.info.refName === "Mirrored Tablet")
        filters.areaLevel = {
          value: item.areaLevel,
          disabled: !1
        };
      else if (item.info.refName === "Forbidden Tome")
        filters.areaLevel = {
          value: item.areaLevel,
          disabled: !1
        }, item.areaLevel < 83 && (filters.areaLevel.max = item.areaLevel);
      else if (item.info.refName === "Inscribed Ultimatum") {
        if (item.areaLevel && (filters.areaLevel = {
          value: item.areaLevel,
          disabled: !1
        }), item.ultimatum) {
          let sacrificed = item.ultimatum.sacrifice ? (ITEM_BY_TRANSLATED("ITEM", item.ultimatum.sacrifice) ?? ITEM_BY_TRANSLATED("UNIQUE", item.ultimatum.sacrifice) ?? ITEM_BY_TRANSLATED("DIVINATION_CARD", item.ultimatum.sacrifice))?.[0] : void 0;
          filters.ultimatum = {
            challenge: item.ultimatum.challenge,
            reward: item.ultimatum.reward,
            sacrifice: sacrificed ? t(opts, sacrificed) : void 0,
            disabled: !1
          };
        }
      } else item.itemLevel && (filters.itemLevel = {
        value: item.itemLevel,
        disabled: !1
      });
      return filters;
    }
    if (item.category === "Map" /* Map */)
      item.info.area?.blighted ? filters.searchExact = {
        baseType: item.info.name,
        baseTypeTrade: t(opts, ITEM_BY_REF("ITEM", "Map")[0]),
        discriminatorTrade: "map",
        sub: {
          baseType: item.mapArea.name,
          baseTypeTrade: item.mapArea.tradeDisc,
          discriminatorTrade: item.info.tradeDisc,
          disabled: !1
        }
      } : item.rarity === "Unique" /* Unique */ && item.uniqueBase ? filters.searchExact = {
        name: item.info.name,
        nameTrade: t(opts, item.info),
        baseTypeTrade: t(opts, item.uniqueBase)
      } : filters.searchExact = {
        baseType: item.info.name,
        baseTypeTrade: t(opts, item.info)
      }, (item.info.refName === "Map" || item.uniqueBase?.refName === "Map") && (filters.searchExact.discriminatorTrade = "map"), item.info.refName === "Blighted Map" ? filters.mapBlighted = { value: "Blighted" } : item.info.refName === "Blight-ravaged Map" ? filters.mapBlighted = { value: "Blight-ravaged" } : item.info.refName === "Map" && (filters.mapBlighted = { value: !1 }), item.mapCompletionReward && (filters.mapCompletionReward = {
        name: item.mapCompletionReward.name,
        nameTrade: t(opts, item.mapCompletionReward)
      }), item.mapTier && (filters.mapTier = {
        value: item.mapTier,
        disabled: !1
      });
    else if (item.info.refName === "Expedition Logbook")
      filters.searchExact = {
        baseType: item.info.name,
        baseTypeTrade: t(opts, item.info)
      }, filters.areaLevel = {
        value: floorToBracket(item.areaLevel, [1, 68, 73, 78, 81, 83]),
        disabled: !1
      };
    else if (item.category === "Chart" /* Chart */)
      filters.searchExact = {
        baseType: item.info.name,
        baseTypeTrade: t(opts, item.info)
      }, filters.searchRelaxed = {
        category: item.category,
        disabled: !1,
        sub: {
          baseType: item.mapArea.name,
          baseTypeTrade: item.mapArea.tradeDisc,
          discriminatorTrade: item.info.tradeDisc,
          disabled: !1
        }
      };
    else if (item.rarity === "Unique" /* Unique */ && item.uniqueBase)
      filters.searchExact = {
        name: item.info.name,
        nameTrade: t(opts, item.info),
        baseTypeTrade: t(opts, item.uniqueBase)
      };
    else if (filters.searchExact = {
      baseType: item.info.name,
      baseTypeTrade: t(opts, item.info)
    }, item.category && CATEGORY_TO_TRADE_ID.has(item.category)) {
      let disabled = opts.exact;
      item.category === "Cluster Jewel" /* ClusterJewel */ || item.category === "Idol" /* Idol */ || item.category === "Graft" /* Graft */ || item.category === "Heist Blueprint" /* HeistBlueprint */ ? disabled = !0 : (item.category === "Sanctum Relic" /* SanctumRelic */ || item.category === "Charm" /* Charm */ || item.category === "Heist Contract" /* HeistContract */) && (disabled = !1), filters.searchRelaxed = {
        category: item.category,
        disabled
      };
    }
    item.sentinelCharge != null && (filters.sentinelCharge = {
      value: item.sentinelCharge,
      disabled: !1
    }), item.quality && item.quality >= 20 && !JEWELLERY.has(item.category) && (item.category === "Flask" /* Flask */ || item.category === "Tincture" /* Tincture */ || opts.exact) && (filters.quality = {
      value: item.quality,
      disabled: item.quality <= 20
    }), !filters.quality && (ARMOUR.has(item.category) || WEAPON.has(item.category)) && (filters.quality = { value: item.quality ?? 0, disabled: !(item.quality > 20) }), item.sockets?.linked && (filters.linkedSockets = {
      value: item.sockets.linked,
      disabled: !1
    });
    let forAdornedJewel = item.rarity === "Magic" /* Magic */ && // item.isCorrupted && -- let the buyer corrupt
    (item.category === "Jewel" /* Jewel */ || item.category === "Abyss Jewel" /* AbyssJewel */);
    if (!item.isUnmodifiable && (item.info.craftable || item.rarity === "Unique" /* Unique */) && (filters.corrupted = {
      value: item.isCorrupted,
      exact: forAdornedJewel
    }), forAdornedJewel ? filters.rarity = {
      value: "magic",
      disabled: !1
    } : opts.exact && item.rarity === "Magic" /* Magic */ && !CONSUMABLE_CRAFTABLE_ITEM.has(item.category) && !MAGIC_ONLY_OR_UNIQUE_ITEM.has(item.category) ? filters.rarity = {
      value: "magic",
      disabled: !0
    } : item.info.craftable && (item.rarity === "Normal" /* Normal */ || item.rarity === "Magic" /* Magic */ || item.rarity === "Rare" /* Rare */) && (filters.rarity = {
      value: "nonunique",
      disabled: !1
    }), item.isMirrored ? filters.mirrored = { disabled: !1, hidden: !1 } : item.info.craftable && !item.isCorrupted && (filters.mirrored = { disabled: !0, hidden: !0 }), item.isSplit ? filters.split = { disabled: !1, hidden: !1 } : (!PERMANENT_SC.includes(opts.league) || opts.exact) && item.info.craftable && !item.isCorrupted && !item.isMirrored && !item.isSynthesised && !item.isFractured && !item.influences.length && (filters.split = { disabled: !0, hidden: !0 }), !item.isFractured && item.info.craftable && !item.isCorrupted && !item.isMirrored && (filters.fractured = { value: !1 }), item.isFoil && (filters.foil = { disabled: !1 }), item.influences.length && item.influences.length <= 2 && (filters.influences = item.influences.map((influence) => ({
      value: influence,
      disabled: !opts.exact
    }))), item.itemLevel && (item.rarity !== "Unique" /* Unique */ && item.category !== "Map" /* Map */ && item.category !== "Jewel" /* Jewel */ && /* https://pathofexile.gamepedia.com/Jewel#Affixes */
    item.category !== "Heist Blueprint" /* HeistBlueprint */ && item.category !== "Heist Contract" /* HeistContract */ && item.category !== "Chart" /* Chart */ && item.category !== "Memory Line" /* MemoryLine */ && item.category !== "Sanctum Relic" /* SanctumRelic */ && item.category !== "Charm" /* Charm */ && item.category !== "Idol" /* Idol */ && item.info.refName !== "Expedition Logbook" && (item.category === "Cluster Jewel" /* ClusterJewel */ ? filters.itemLevel = {
      value: floorToBracket(item.itemLevel, [1, 50, 68, 75, 84]),
      max: ceilToBracket(item.itemLevel, [100, 74, 67, 49]),
      disabled: !opts.exact
    } : filters.itemLevel = {
      value: Math.min(item.itemLevel, 86),
      disabled: !opts.exact || item.category === "Flask" /* Flask */ || item.category === "Tincture" /* Tincture */
    }), item.rarity === "Unique" /* Unique */ && (item.isUnidentified && item.info.refName === "Watcher's Eye" && (filters.itemLevel = {
      value: item.itemLevel,
      disabled: !1
    }), item.itemLevel >= 75 && [
      "Agnerod",
      "Agnerod East",
      "Agnerod North",
      "Agnerod South",
      "Agnerod West"
    ].includes(item.info.refName)))) {
      let normalizedLvl = item.itemLevel >= 82 ? 82 : item.itemLevel >= 80 ? 80 : item.itemLevel >= 78 ? 78 : 75;
      filters.itemLevel = {
        value: normalizedLvl,
        disabled: !1
      };
    }
    return item.isUnidentified && (filters.unidentified = {
      value: !0,
      disabled: item.rarity !== "Unique" /* Unique */
    }), item.isVeiled && (filters.veiled = {
      statRefs: item.statsByType.filter((calc) => calc.type === "veiled" /* Veiled */).map((calc) => calc.stat.ref),
      disabled: !1
    }, item.rarity !== "Unique" /* Unique */ && filters.itemLevel && (filters.itemLevel.disabled = !1)), item.rarity === "Unique" /* Unique */ && (filters.foulborn = {
      value: !!item.isFoulborn
    }, filters.vestigial = {
      value: !!item.isVestigial
    }), (item.category === "Heist Contract" /* HeistContract */ || item.category === "Heist Blueprint" /* HeistBlueprint */ || item.category === "Chart" /* Chart */) && item.rarity !== "Unique" /* Unique */ && (filters.areaLevel = {
      value: item.areaLevel,
      disabled: !1
    }), filters;
  }
  function createGemFilters(item, filters, opts) {
    if (!item.info.gem.transfigured)
      filters.searchExact = {
        baseType: item.info.name,
        baseTypeTrade: t(opts, item.info)
      };
    else {
      let normalGem = ITEM_BY_REF("GEM", item.info.gem.normalVariant)[0];
      filters.searchExact = {
        baseType: item.info.name,
        baseTypeTrade: t(opts, normalGem),
        discriminatorTrade: item.info.tradeDisc
      };
    }
    return item.vaalGem && (filters.searchExact.sub = {
      baseType: item.vaalGem.name,
      baseTypeTrade: t(opts, item.vaalGem),
      discriminatorTrade: item.info.tradeDisc,
      disabled: !1
    }), filters.corrupted = {
      value: item.isCorrupted
    }, !item.imbuedGem && item.isCorrupted && item.gemLevel >= 20 && (filters.imbuedGem = {
      disabled: !0
    }), filters.gemLevel = {
      value: item.gemLevel,
      disabled: item.gemLevel < item.info.gem.maxLevel
    }, item.quality && (filters.quality = {
      value: item.quality,
      disabled: item.info.gem.maxLevel === 1 ? !1 : item.info.gem.maxLevel === 20 && !item.info.gem.transfigured ? item.quality < 16 : item.quality < 20
    }), filters;
  }
  function t(opts, info) {
    return opts.useEn ? info.refName : info.name;
  }
  function floorToBracket(value, brackets) {
    let prev = brackets[0];
    for (let num2 of brackets) {
      if (num2 > value)
        return prev;
      prev = num2;
    }
    return prev;
  }
  function ceilToBracket(value, brackets) {
    let prev = brackets[0];
    for (let num2 of brackets) {
      if (num2 < value)
        return prev;
      prev = num2;
    }
    return prev;
  }

  // poe1/src/web/price-check/filters/fractured-toggle.ts
  function hasTwins(item) {
    return !item.isCorrupted && !item.isMirrored;
  }
  function sameIds2(a, b) {
    return a.length === b.length && a.every((id, i) => id === b[i]);
  }
  function fracturedIds(filter) {
    if (!filter.sources.length || !filter.sources.every((s2) => s2.modifier.info.type === "fractured" /* Fractured */)) return null;
    let src = filter.sources[0], fractured = src.stat.stat.trade.ids.fractured, base;
    if (filter.tag === "pseudo" /* Pseudo */) {
      if (filter.sources.length !== 1 || src.contributes?.value !== src.stat.roll?.value) return null;
      base = pseudoStatByRef(filter.statRef)?.trade.ids.pseudo;
    } else
      base = src.stat.stat.trade.ids.explicit;
    return !base?.length || !fractured?.length || !sameIds2(filter.tradeId, base) && !sameIds2(filter.tradeId, fractured) ? null : { base, fractured };
  }
  function revealFracturedRows(filters, item) {
    if (!item.isFractured) return;
    let groups = /* @__PURE__ */ new Map(), pseudo = [], aggregated = [];
    for (let f of filters) {
      if (f.group) continue;
      let ids = fracturedIds(f);
      if (!ids) continue;
      let key = ids.fractured.join("|");
      f.fromAggregate ? aggregated.push([key, f]) : f.tag === "pseudo" /* Pseudo */ ? pseudo.push([key, f]) : groups.set(key, [...groups.get(key) ?? [], f]);
    }
    if (!hasTwins(item))
      for (let [key, f] of pseudo)
        groups.has(key) || (f.hidden = void 0);
    for (let rows of groups.values()) {
      let primary = rows.find((f) => f.tag !== "fractured" /* Fractured */) ?? rows[0];
      primary.hidden = void 0, primary.tag === "fractured" /* Fractured */ && (primary.tag = "explicit" /* Explicit */, primary.tradeId = [...fracturedIds(primary).base]);
      for (let other of rows)
        other !== primary && other.hidden == null && (other.hidden = "filters.hide_for_crafting");
    }
    for (let [key, f] of aggregated)
      groups.has(key) && (f.hidden = "filters.hide_for_crafting");
  }

  // poe1/src/web/price-check/filters/create-presets.ts
  var ROMAN_NUMERALS = ["I", "II", "III", "IV", "V"];
  function createPresets(item, opts) {
    let result = createPresetsUpstream(item, opts);
    for (let p of result.presets) markMechanismEligibility(p.stats, item);
    return result;
  }
  function createPresetsUpstream(item, opts) {
    if (item.info.refName === "Expedition Logbook")
      return {
        active: ROMAN_NUMERALS[0],
        presets: item.logbookAreaMods.map((area, idx) => ({
          id: ROMAN_NUMERALS[idx],
          filters: createFilters(item, { ...opts, exact: !0 }),
          stats: createExactStatFilters(item, sumStatsByModType(area), opts)
        }))
      };
    if (item.info.refName === "Mercenary Warrant")
      return {
        active: "filters.preset_exact",
        presets: [{
          id: "filters.preset_exact",
          filters: createFilters(item, { ...opts, exact: !0 }),
          stats: createMercenaryFilters(item)
        }]
      };
    if (!item.info.craftable && item.rarity !== "Unique" /* Unique */ || item.isUnidentified || item.rarity === "Normal" /* Normal */ || item.category === "Flask" /* Flask */ && item.rarity !== "Unique" /* Unique */ || item.category === "Tincture" /* Tincture */ && item.rarity !== "Unique" /* Unique */ || item.category === "Sanctum Relic" /* SanctumRelic */ && item.rarity !== "Unique" /* Unique */ || item.category === "Idol" /* Idol */ && item.rarity !== "Unique" /* Unique */ || item.category === "Charm" /* Charm */ || item.category === "Map" /* Map */ || item.category === "Memory Line" /* MemoryLine */ || item.category === "Invitation" /* Invitation */ || item.category === "Heist Contract" /* HeistContract */ || item.category === "Heist Blueprint" /* HeistBlueprint */ || item.category === "Chart" /* Chart */ || item.category === "Sentinel" /* Sentinel */) {
      if (item.rarity !== "Unique" /* Unique */ && (item.category === "Map" /* Map */ && !item.mapCompletionReward || item.category === "Chart" /* Chart */)) {
        let bulkPreset = {
          id: "filters.preset_bulk",
          filters: createFilters(item, { ...opts, exact: !0 }),
          stats: createExactStatFilters(item, item.statsByType, { ...opts, mode: "bulk" })
        };
        if (item.rarity === "Rare" /* Rare */ && !item.isUnidentified && !item.info.area?.blighted) {
          let propsPreset = {
            id: "filters.preset_pseudo",
            filters: createFilters(item, { ...opts, exact: !0 }),
            stats: createExactStatFilters(item, item.statsByType, { ...opts, mode: "props" })
          };
          return {
            active: item.category === "Chart" /* Chart */ && item.mapArea.area.special ? bulkPreset.id : propsPreset.id,
            presets: [propsPreset, bulkPreset]
          };
        } else
          return { active: bulkPreset.id, presets: [bulkPreset] };
      }
      return {
        active: "filters.preset_exact",
        presets: [{
          id: "filters.preset_exact",
          filters: createFilters(item, { ...opts, exact: !0 }),
          stats: createExactStatFilters(item, item.statsByType, opts)
        }]
      };
    }
    let pseudoPreset = {
      id: "filters.preset_pseudo",
      filters: createFilters(item, { ...opts, exact: !1 }),
      stats: initUiModFilters(item, opts)
    };
    revealFracturedRows(pseudoPreset.stats, item);
    let likelyFinishedItem = item.rarity === "Unique" /* Unique */ || item.statsByType.some((calc) => calc.type === "crafted" /* Crafted */) || item.quality === 20 && !item.memoryStrands || // quality > 20 can be used for selling bases, quality < 20 drops sometimes
    item.isCorrupted || item.isMirrored, hasCraftingValue = item.isSynthesised || item.isFractured || item.influences.length || item.category === "Cluster Jewel" /* ClusterJewel */ || item.category === "Jewel" /* Jewel */ && item.rarity === "Magic" /* Magic */ || item.category !== "Jewel" /* Jewel */ && item.category !== "Abyss Jewel" /* AbyssJewel */ && item.itemLevel >= 82;
    if (likelyFinishedItem || !hasCraftingValue)
      return { active: pseudoPreset.id, presets: [pseudoPreset] };
    let baseItemPreset = {
      id: "filters.preset_base_item",
      filters: createFilters(item, { ...opts, exact: !0 }),
      stats: createExactStatFilters(item, item.statsByType, opts)
    };
    return {
      active: pseudoPreset.id,
      presets: [pseudoPreset, baseItemPreset]
    };
  }

  // poe1/src/web/price-check/trade/pathofexile-bulk.ts
  function exchangeUrl(ctx, leagueId) {
    return `${apiBase(ctx.realm)}/api/trade/exchange/${encodeURIComponent(leagueId)}`;
  }
  async function requestTradeResultList2(ctx, body, leagueId) {
    let { limits: RATE_LIMIT_RULES, cache } = tradeSession(ctx.realm), data = cache.get([ctx.realm, "exchange", body, leagueId]);
    if (!data) {
      preventQueueCreation([
        { count: 1, limiters: RATE_LIMIT_RULES.EXCHANGE }
      ]), await RateLimiter.waitMulti(RATE_LIMIT_RULES.EXCHANGE);
      let response = await ctx.http(exchangeUrl(ctx, leagueId), {
        method: "POST",
        headers: {
          Accept: "application/json",
          "Content-Type": "application/json"
        },
        body: JSON.stringify(body)
      });
      adjustRateLimits(RATE_LIMIT_RULES.EXCHANGE, response.headers, ctx.latencySeconds);
      let _data = await response.json();
      if (_data.error)
        throw new Error(_data.error.message);
      data = _data, cache.set([ctx.realm, "exchange", body, leagueId], data, Cache.deriveTtl(...RATE_LIMIT_RULES.EXCHANGE));
    }
    return data;
  }
  function toPricingResult(result, opts, offer) {
    return {
      id: result.id,
      relativeDate: DateTime.fromISO(result.listing.indexed).toRelative({ style: "short" }) ?? "",
      exchangeAmount: result.listing.offers[offer].exchange.amount,
      itemAmount: result.listing.offers[offer].item.amount,
      stock: result.listing.offers[offer].item.stock,
      isMine: result.listing.account.name === opts.accountName,
      ign: result.listing.account.lastCharacterName,
      accountName: result.listing.account.name,
      accountStatus: result.listing.account.online ? result.listing.account.online.status === "afk" ? "afk" : "online" : "offline"
    };
  }
  function createTradeRequest2(filters, item, have) {
    return {
      engine: "new",
      query: {
        have,
        want: [tradeTag(item)],
        status: {
          option: filters.trade.offline ? "any" : filters.trade.onlineInLeague ? "onlineleague" : "online"
        },
        minimum: filters.stackSize && !filters.stackSize.disabled ? filters.stackSize.value : void 0
        // fulfillable: null
      },
      sort: { have: "asc" }
    };
  }
  var SHOW_RESULTS = 20, API_FETCH_LIMIT = 100;
  async function execBulkSearch(ctx, item, filters, have) {
    let opts = { accountName: ctx.accountName }, query = await requestTradeResultList2(
      ctx,
      createTradeRequest2(filters, item, have),
      filters.trade.league
    ), offer = 0, results = Object.values(query.result).filter((result) => result.listing.offers.length === 1);
    return have.map((tradeTag2) => {
      let resultsTag = results.filter((result) => result.listing.offers[offer].exchange.currency === tradeTag2);
      if (tradeTag2 === "chaos" && resultsTag.length < SHOW_RESULTS && query.total > API_FETCH_LIMIT) return null;
      let listed = resultsTag.sort((a, b) => a.listing.offers[offer].exchange.amount / a.listing.offers[offer].item.amount - b.listing.offers[offer].exchange.amount / b.listing.offers[offer].item.amount).slice(0, SHOW_RESULTS).map((result) => toPricingResult(result, opts, offer)), chaosIsLoaded = tradeTag2 === "divine" && resultsTag.length < results.length && (results.length - resultsTag.length >= SHOW_RESULTS || query.total <= API_FETCH_LIMIT);
      return {
        queryId: query.id,
        haveTag: tradeTag2,
        // this is a best guess when making request with multiple `have` currencies
        total: chaosIsLoaded ? resultsTag.length : query.total - (results.length - resultsTag.length),
        listed
      };
    });
  }

  // poe1/src/index.ts
  var loadedLang, markers = {}, LANGUAGES = ["cmn-Hant", "en"], queue = Promise.resolve();
  function serial(fn) {
    let run = queue.then(fn, fn);
    return queue = run.catch(() => {
    }), run;
  }
  async function loadData(source2, lang) {
    return await serial(async () => {
      loadedLang === void 0 ? (configureDataSource(source2), await init(lang)) : loadedLang !== lang ? (configureDataSource(source2), await loadForLang(lang)) : await activateLangData(lang), loadedLang = lang, markers = await loadMarkers();
    });
  }
  async function loadMarkers() {
    let out = {};
    for (let l2 of LANGUAGES)
      try {
        let m = markersFromClientStrings(await clientStringsFor(l2));
        m && (out[l2] = m);
      } catch (e) {
        console.error(`[poe1] 讀取 ${l2} client_strings 失敗,查價時不會自動判斷這個語言:`, e);
      }
    return out;
  }
  function detectItemLanguage(text) {
    return detectItemTextLanguage(text, markers);
  }
  async function prepareItemText(text, realm) {
    return await serial(async () => {
      let clientLanguage = loadedLang, detected = detectItemLanguage(text);
      if (clientLanguage === void 0) return { detected, lang: detected ?? "cmn-Hant" };
      let lang = chooseParseLanguage(realm, clientLanguage, detected);
      return await activateLangData(lang), { detected, lang, clientLanguage };
    });
  }
  function dataLanguage() {
    return ACTIVE_LANG;
  }
  function parseClipboard2(text) {
    let result = parseClipboard(text);
    if (result.isErr()) return { ok: !1, error: result.error };
    let item = result.value;
    return { ok: !0, item, unknownModifiers: item.unknownModifiers.map((m) => m.text) };
  }
  function toUpstreamPresetOptions(opts) {
    return {
      league: opts.league,
      merchantOnly: opts.merchantOnly,
      collapseListings: opts.collapseListings,
      activateStockFilter: opts.activateStockFilter,
      searchStatRange: opts.searchStatRange,
      currency: opts.currency,
      useEn: useEnglishNames(opts.realm, opts.clientLanguage)
    };
  }
  function createPresets2(item, opts) {
    return createPresets(item, toUpstreamPresetOptions(opts));
  }
  function createTradeRequest3(preset) {
    return createTradeRequest(preset.filters, preset.stats);
  }
  function apiToSatisfySearch2(item, preset) {
    return apiToSatisfySearch(item, preset.stats, preset.filters);
  }
  function webSearchUrl(realm, league, request, searchId) {
    let base = `https://${REALMS[realm].host}/trade/search/${encodeURIComponent(league)}`;
    return searchId ? `${base}/${searchId}` : `${base}?q=${encodeURIComponent(JSON.stringify(request))}`;
  }
  function webExchangeUrl(realm, league, searchId) {
    let base = `https://${REALMS[realm].host}/trade/exchange/${encodeURIComponent(league)}`;
    return searchId ? `${base}/${searchId}` : base;
  }
  function bulkHaveCurrencies(item) {
    return item.info.refName === "Chaos Orb" ? ["divine"] : item.info.refName === "Divine Orb" ? ["chaos"] : ["divine", "chaos"];
  }
  async function searchPrices(ctx, preset, progress = {}, maxResults = 20) {
    let request = createTradeRequest3(preset), search2 = await requestTradeResultList(ctx, request, preset.filters.trade.league);
    progress.onSearch?.(search2);
    let results = [], ids = search2.result.slice(0, maxResults), r1 = ids.length > 0 ? requestResults(ctx, search2.id, ids.slice(0, 10)).then((r) => {
      results.push(...r), progress.onBatch?.(r);
    }) : Promise.resolve(), r2 = ids.length > 10 ? requestResults(ctx, search2.id, ids.slice(10, 20)).then((r) => r1.then(() => {
      results.push(...r), progress.onBatch?.(r);
    })) : Promise.resolve();
    return await Promise.all([r1, r2]), { search: search2, request, results };
  }
  async function bulkPrices(ctx, item, filters) {
    let have = bulkHaveCurrencies(item), request = createTradeRequest2(filters, item, have), results = await execBulkSearch(ctx, item, filters, have);
    return { have, request, results };
  }
  var poe1Adapter = {
    id: "poe1",
    loadData,
    prepareItemText,
    dataLanguage,
    parseClipboard: parseClipboard2,
    createPresets: (item, opts) => createPresets2(item, opts).presets,
    createTradeRequest: createTradeRequest3,
    apiToSatisfySearch: apiToSatisfySearch2,
    webSearchUrl: (realm, league, request) => webSearchUrl(realm, league, request)
  };

  // core/src/ninja/keys.ts
  function currencyKey(name) {
    return "currency|" + name;
  }
  function cardKey(name) {
    return "card|" + name;
  }
  function gemLevelBucket(level) {
    return level >= 21 ? 21 : level >= 20 ? 20 : 1;
  }
  function gemQualityBucket(quality) {
    return quality >= 23 ? 23 : quality >= 20 ? 20 : 0;
  }
  function gemKey(name, level, quality, corrupted) {
    let k = `gem|${name}|${gemLevelBucket(level)}|${gemQualityBucket(quality)}`;
    return corrupted && (k += "|c"), k;
  }
  function uniqueKey(name, baseType, links = 0) {
    let k = `unique|${name}|${baseType}`;
    return links >= 6 && (k += "|6L"), k;
  }
  function mapKey(name, tier) {
    return `map|${name}|T${tier}`;
  }

  // core/src/ninja/client.ts
  var NINJA_ORIGIN = "https://poe.ninja", IMAGE_ORIGIN = "https://web.poecdn.com";
  var LOW_CONFIDENCE_MIN_COUNT = 5;
  function isObj(v) {
    return typeof v == "object" && v !== null && !Array.isArray(v);
  }
  function str(o, k) {
    let v = o[k];
    return typeof v == "string" ? v : "";
  }
  function num(o, k, def) {
    let v = o[k];
    return typeof v == "number" && Number.isFinite(v) ? v : def;
  }
  function bool(o, k) {
    return o[k] === !0;
  }
  function sparklineOf(o, k) {
    let s2 = o[k];
    if (!(!isObj(s2) || !Array.isArray(s2.data)))
      return s2.data.map((v) => typeof v == "number" && Number.isFinite(v) ? v : null);
  }
  function sparklineChangeOf(o, k) {
    let s2 = o[k];
    if (!isObj(s2)) return;
    let v = s2.totalChange;
    return typeof v == "number" && Number.isFinite(v) ? v : void 0;
  }
  function itemSparkKey(o) {
    return isObj(o.sparkLine) ? "sparkLine" : "sparkline";
  }
  function rateOf(rates, unit) {
    let v = rates[unit];
    return typeof v == "number" && Number.isFinite(v) ? v : 0;
  }
  function chaosFactor(doc) {
    if (!isObj(doc) || !isObj(doc.core)) return { factor: 1 };
    let core = doc.core, primary = str(core, "primary"), rates = isObj(core.rates) ? core.rates : {}, rChaos = rateOf(rates, "chaos"), rDivine = rateOf(rates, "divine"), rExalted = rateOf(rates, "exalted"), withExalted = (r) => r.factor > 0 ? primary === "exalted" ? { ...r, chaosPerExalted: r.factor } : rExalted > 0 ? { ...r, chaosPerExalted: r.factor / rExalted } : r : r;
    return primary === "" || primary === "chaos" ? withExalted({ factor: 1, chaosPerDivine: rDivine > 0 ? 1 / rDivine : void 0 }) : primary === "divine" ? rChaos <= 0 ? { factor: 0 } : withExalted({ factor: rChaos, chaosPerDivine: rChaos }) : rChaos <= 0 ? { factor: 0 } : withExalted({ factor: rChaos, chaosPerDivine: rDivine > 0 ? rChaos / rDivine : void 0 });
  }
  function lowConfidence(count) {
    return count > 0 && count < LOW_CONFIDENCE_MIN_COUNT;
  }
  function parseExchangeOverview(doc, type) {
    if (!isObj(doc)) throw new Error("exchange 回應不是物件");
    let { factor, chaosPerDivine, chaosPerExalted } = chaosFactor(doc);
    if (factor <= 0) throw new Error("exchange 回應的計價單位無法換算成混沌石");
    if (!Array.isArray(doc.lines)) throw new Error("exchange 回應缺 lines");
    let toKey = type === "DivinationCard" ? cardKey : currencyKey, idOf = (o) => {
      let v = o.id;
      return typeof v == "string" ? v : typeof v == "number" && Number.isInteger(v) ? String(v) : "";
    }, byId = /* @__PURE__ */ new Map();
    if (Array.isArray(doc.items))
      for (let it of doc.items) {
        if (!isObj(it)) continue;
        let id = idOf(it);
        id && str(it, "name") && byId.set(id, it);
      }
    let lines = [];
    for (let l2 of doc.lines) {
      if (!isObj(l2)) continue;
      let id = idOf(l2), v = num(l2, "primaryValue", 0), item = byId.get(id);
      if (!id || !item || !(v > 0)) continue;
      let image = str(item, "image"), line = {
        key: toKey(str(item, "name")),
        chaos: v * factor,
        count: 0,
        lowConfidence: !1,
        type,
        detailsId: str(item, "detailsId") || void 0,
        icon: image ? image.startsWith("/") ? IMAGE_ORIGIN + image : image : void 0,
        sparkline: sparklineOf(l2, "sparkline")
      }, change = sparklineChangeOf(l2, "sparkline");
      change !== void 0 && (line.sparklineChange = change);
      let vol = num(l2, "volumePrimaryValue", -1);
      vol >= 0 && (line.volumeChaos = vol * factor);
      let mvc = str(l2, "maxVolumeCurrency");
      mvc && (line.maxVolumeCurrency = mvc);
      let mvr = num(l2, "maxVolumeRate", 0);
      mvr > 0 && (line.maxVolumeRate = mvr), lines.push(line);
    }
    return { lines, chaosPerDivine, chaosPerExalted };
  }
  function parseItemOverview(doc, type) {
    if (!isObj(doc)) throw new Error("item overview 回應不是物件");
    let { factor, chaosPerDivine, chaosPerExalted } = chaosFactor(doc);
    if (!Array.isArray(doc.lines)) throw new Error("item overview 回應缺 lines");
    let lines = [];
    for (let l2 of doc.lines) {
      if (!isObj(l2)) continue;
      let name = str(l2, "name"), chaos = num(l2, "chaosValue", 0);
      if (chaos <= 0 && factor > 0 && (chaos = num(l2, "primaryValue", 0) * factor), !name || !(chaos > 0)) continue;
      let count = Math.trunc(num(l2, "count", num(l2, "listingCount", 0))), key;
      if (type === "SkillGem")
        key = gemKey(name, Math.trunc(num(l2, "gemLevel", 1)), Math.trunc(num(l2, "gemQuality", 0)), bool(l2, "corrupted"));
      else if (type === "DivinationCard")
        key = cardKey(name);
      else if (type === "Map") {
        let tier = Math.trunc(num(l2, "mapTier", 0));
        if (tier <= 0) continue;
        key = mapKey(name, tier);
      } else type === "UniqueMap" ? key = uniqueKey(name, str(l2, "baseType"), 0) : key = uniqueKey(name, str(l2, "baseType"), Math.trunc(num(l2, "links", 0)));
      let spark = itemSparkKey(l2), line = {
        key,
        chaos,
        count,
        lowConfidence: lowConfidence(count),
        type,
        detailsId: str(l2, "detailsId") || void 0,
        icon: str(l2, "icon") || void 0,
        sparkline: sparklineOf(l2, spark)
      }, change = sparklineChangeOf(l2, spark);
      change !== void 0 && (line.sparklineChange = change), lines.push(line);
    }
    return { lines, chaosPerDivine, chaosPerExalted };
  }
  function ninjaItemOverviewUrl(game, league, type) {
    return `${NINJA_ORIGIN}/${game}/api/economy/stash/current/item/overview?league=${encodeURIComponent(league)}&type=${encodeURIComponent(type)}`;
  }
  function ninjaExchangeUrl(game, league, type) {
    return `${NINJA_ORIGIN}/${game}/api/economy/exchange/current/overview?league=${encodeURIComponent(league)}&type=${encodeURIComponent(type)}`;
  }

  // core/src/ninja/lookup.ts
  function variantParts(variant) {
    return (variant ?? "").split(",").map((s2) => s2.trim()).filter(Boolean);
  }
  function linksOf(query) {
    if (query.links != null) return query.links;
    let m = variantParts(query.variant).map((p) => /^(\d)L$/.exec(p)).find(Boolean);
    return m ? Number(m[1]) : 0;
  }
  var uniqueFirstIndex = /* @__PURE__ */ new WeakMap();
  function uniqueFirstKey(prices, name, want6L) {
    let idx = uniqueFirstIndex.get(prices);
    if (!idx) {
      idx = /* @__PURE__ */ new Map();
      for (let k of Object.keys(prices)) {
        if (!k.startsWith("unique|")) continue;
        let slot = k.endsWith("|6L") ? "six" : "plain", from = 7;
        for (; ; ) {
          let bar = k.indexOf("|", from);
          if (bar < 0) break;
          let prefix = k.slice(0, bar + 1), e2 = idx.get(prefix);
          e2 || idx.set(prefix, e2 = {}), e2[slot] === void 0 && (e2[slot] = k), from = bar + 1;
        }
      }
      uniqueFirstIndex.set(prices, idx);
    }
    let e = idx.get(`unique|${name}|`);
    return e ? e[want6L ? "six" : "plain"] : void 0;
  }
  function candidateKeys(query, prices) {
    let { ns, name } = query;
    switch (ns) {
      case "DIVINATION_CARD":
        return [cardKey(name)];
      case "GEM": {
        let m = /^(\d+)(?:\/(\d+))?(c)?$/.exec((query.variant ?? "").trim());
        return m ? [gemKey(name, Number(m[1]), m[2] ? Number(m[2]) : 0, !!m[3])] : [gemKey(name, 1, 0, !1)];
      }
      case "ITEM": {
        let tier = variantParts(query.variant).map((p) => /^T(\d+)$/.exec(p)).find(Boolean);
        return tier && Number(tier[1]) > 0 ? [mapKey(name, Number(tier[1]))] : [currencyKey(name)];
      }
      case "UNIQUE": {
        let links = linksOf(query), keys = (query.baseType ? [query.baseType] : variantParts(query.variant).filter((p) => !/^\dL$/.test(p))).map((b) => uniqueKey(name, b, links));
        if (!query.baseType) {
          let first = uniqueFirstKey(prices, name, links >= 6);
          first && keys.push(first);
        }
        return keys;
      }
      default:
        return [];
    }
  }
  function lookupPrice(snapshot, query) {
    if (!snapshot) return null;
    for (let key of candidateKeys(query, snapshot.prices)) {
      let entry = snapshot.prices[key];
      if (entry) return { key, entry };
    }
    return null;
  }
  var CATEGORY_SLUG = {
    Currency: "currency",
    Fragment: "fragments",
    DeliriumOrb: "delirium-orbs",
    Fossil: "fossils",
    Resonator: "resonators",
    Oil: "oils",
    Essence: "essences",
    Map: "maps",
    Tattoo: "tattoos",
    Omen: "omens",
    Thread: "threads",
    Runegraft: "runegrafts",
    DivinationCard: "divination-cards",
    UniqueJewel: "unique-jewels",
    UniqueFlask: "unique-flasks",
    UniqueWeapon: "unique-weapons",
    UniqueArmour: "unique-armours",
    UniqueAccessory: "unique-accessories",
    UniqueMap: "unique-maps",
    SkillGem: "skill-gems"
  };
  function ninjaCategorySlug(type) {
    return CATEGORY_SLUG[type] ?? type.replace(/([a-z0-9])([A-Z])/g, "$1-$2").toLowerCase();
  }
  function ninjaLeagueSlug(league) {
    switch (league) {
      case "Standard":
        return "standard";
      case "Hardcore":
        return "hardcore";
      default: {
        let slug = league.replace("Hardcore ", "").toLowerCase();
        return league.startsWith("Hardcore ") && (slug += "hc"), slug;
      }
    }
  }
  function denseInfoToDetailsId(info) {
    return (info.variant ? `${info.name}, ${info.variant}` : info.name).normalize("NFKD").replace(/[^a-zA-Z0-9:\- ]/g, "").toLowerCase().replace(/ /g, "-");
  }
  function ninjaDetailsUrl(game, league, hit, query) {
    let detailsId = hit.entry.id ?? denseInfoToDetailsId(query);
    return `https://poe.ninja/${game}/economy/${ninjaLeagueSlug(league)}/${ninjaCategorySlug(hit.entry.t)}/${detailsId}`;
  }

  // core/src/ninja/units.ts
  function pos(n2) {
    return typeof n2 == "number" && Number.isFinite(n2) && n2 > 0 ? n2 : void 0;
  }
  function autoCurrencyPoe1(value, rates) {
    let div = pos(rates.divineRate) ?? 9999;
    return Array.isArray(value) ? value[1] > div ? { min: value[0] / div, max: value[1] / div, currency: "div" } : { min: value[0], max: value[1], currency: "chaos" } : value > div * 0.94 ? value < div * 1.06 ? { min: 1, max: 1, currency: "div" } : { min: value / div, max: value / div, currency: "div" } : { min: value, max: value, currency: "chaos" };
  }

  // android-entry/entry.ts
  var UPSTREAM = "ExileAppraiser v0.3.13 (9c08051922e538780ddc0099a0374ab4808d36d7)", session, http, rawHttp, loadedLang2, dataSource2;
  function configure(source2, fetcher) {
    dataSource2 = source2, rawHttp = fetcher, http = withRetryAfter(fetcher, {});
  }
  async function ensureData(lang) {
    if (!dataSource2) throw new Error("資料來源尚未設定");
    loadedLang2 !== lang && (await poe1Adapter.loadData(dataSource2, lang), loadedLang2 = lang);
  }
  function statJson(filter, index) {
    return filter.group ? {
      index,
      group: filter.group,
      text: filter.meta.text,
      tradeId: filter.meta.tradeId,
      statRef: filter.meta.statRef,
      tag: filter.meta.tag,
      disabled: filter.meta.disabled,
      sources: [],
      children: filter.stats.map((s2, i) => statJson(s2, i))
    } : {
      index,
      text: filter.text,
      tradeId: filter.tradeId,
      statRef: filter.statRef,
      tag: filter.tag,
      disabled: filter.disabled,
      hidden: filter.hidden,
      roll: filter.roll && {
        value: filter.roll.value,
        min: filter.roll.min,
        max: filter.roll.max,
        defaultMin: filter.roll.default.min,
        defaultMax: filter.roll.default.max,
        boundsMin: filter.roll.bounds?.min,
        boundsMax: filter.roll.bounds?.max,
        dp: filter.roll.dp,
        negated: filter.roll.isNegated
      },
      option: filter.option?.value,
      sources: (filter.sources ?? []).map((source2) => ({
        type: source2.modifier?.info?.type,
        generation: source2.modifier?.info?.generation,
        name: source2.modifier?.info?.name,
        tier: source2.modifier?.info?.tier,
        rank: source2.modifier?.info?.rank,
        statCount: source2.modifier?.stats?.length ?? 0,
        value: source2.contributes?.value,
        min: source2.contributes?.min,
        max: source2.contributes?.max
      }))
    };
  }
  function itemJson(item) {
    return {
      name: item.info.name,
      refName: item.info.refName,
      namespace: item.info.namespace,
      baseName: item.uniqueBase?.name ?? (item.info.namespace === "ITEM" ? item.info.name : void 0),
      baseRef: item.uniqueBase?.refName ?? (item.info.namespace === "ITEM" ? item.info.refName : void 0),
      rarity: item.rarity,
      category: item.category,
      itemLevel: item.itemLevel,
      quality: item.quality,
      gemLevel: item.gemLevel,
      mapTier: item.mapTier,
      linked: item.sockets?.linked,
      corrupted: item.isCorrupted,
      unidentified: item.isUnidentified,
      mirrored: item.isMirrored ?? !1,
      fractured: item.isFractured ?? !1,
      synthesised: item.isSynthesised ?? !1,
      foulborn: item.isFoulborn ?? !1,
      influences: item.influences,
      unknown: item.unknownModifiers.map((m) => m.text),
      stackSize: item.stackSize?.value
    };
  }
  function presetJson(preset) {
    let f = preset.filters;
    return {
      id: preset.id,
      stats: preset.stats.map((s2, i) => statJson(s2, i)),
      filters: {
        itemLevel: f.itemLevel && { value: f.itemLevel.value, max: f.itemLevel.max, disabled: f.itemLevel.disabled },
        gemLevel: f.gemLevel && { value: f.gemLevel.value, max: f.gemLevel.max, disabled: f.gemLevel.disabled },
        quality: f.quality && { value: f.quality.value, max: f.quality.max, disabled: f.quality.disabled },
        linkedSockets: f.linkedSockets && { value: f.linkedSockets.value, disabled: f.linkedSockets.disabled },
        corrupted: f.corrupted && { value: f.corrupted.value, exact: f.corrupted.exact ?? !1 },
        rarity: f.rarity && { value: f.rarity.value, disabled: f.rarity.disabled },
        searchName: f.searchExact.name ?? f.searchExact.baseType ?? ""
      }
    };
  }
  async function appraise(text, opts) {
    let clientLanguage = opts.clientLanguage ?? (opts.realm === "tw", "cmn-Hant");
    await ensureData(clientLanguage);
    let langInfo = await poe1Adapter.prepareItemText(text, opts.realm), parsed = poe1Adapter.parseClipboard(text);
    if (!parsed.ok) return { ok: !1, error: parsed.error, language: langInfo.lang };
    let league = opts.league || "Standard", { presets, active } = createPresets2(parsed.item, {
      league,
      realm: opts.realm,
      clientLanguage: langInfo.lang,
      searchStatRange: opts.searchStatRange ?? 10,
      currency: null,
      collapseListings: "api",
      activateStockFilter: !1,
      merchantOnly: !1
    });
    return session = { item: parsed.item, realm: opts.realm, league, lang: langInfo.lang, presets, active }, {
      ok: !0,
      language: langInfo.lang,
      upstream: UPSTREAM,
      item: itemJson(parsed.item),
      active,
      presets: presets.map(presetJson)
    };
  }
  function applyEdits(preset, stats, filters) {
    for (let edit of stats) {
      let target = preset.stats[edit.index];
      if (!target) continue;
      let stat2 = target.group ? edit.child === void 0 ? target.meta : target.stats[edit.child] : target;
      stat2 && (edit.disabled !== void 0 && (stat2.disabled = edit.disabled), stat2.roll && (edit.min !== void 0 && (stat2.roll.min = edit.min === null ? "" : edit.min), edit.max !== void 0 && (stat2.roll.max = edit.max === null ? "" : edit.max)));
    }
    let f = preset.filters;
    for (let key of ["itemLevel", "gemLevel", "quality"]) {
      let edit = filters[key], current = f[key];
      edit && current && (edit.disabled !== void 0 && (current.disabled = edit.disabled), edit.value !== void 0 && (current.value = edit.value));
    }
    filters.linkedSockets && f.linkedSockets && filters.linkedSockets.disabled !== void 0 && (f.linkedSockets.disabled = filters.linkedSockets.disabled), filters.online !== void 0 && (f.trade.offline = !filters.online);
  }
  async function search(presetId, stats, filters, send) {
    if (!session) return { ok: !1, error: "尚未解析物品" };
    if (!http) return { ok: !1, error: "網路尚未設定" };
    await ensureData(session.lang);
    let preset = session.presets.find((p) => p.id === presetId) ?? session.presets[0];
    applyEdits(preset, stats, filters);
    let api = apiToSatisfySearch2(session.item, preset), ctx = { http, realm: session.realm, latencySeconds: 0, accountName: "" };
    if (api === "bulk") {
      let webUrl = webExchangeUrl(session.realm, session.league);
      if (!send) return { ok: !0, api, webUrl };
      let { have, results: results2 } = await bulkPrices(ctx, session.item, preset.filters);
      return { ok: !0, api, webUrl, have, bulk: results2 };
    }
    let request = createTradeRequest3(preset);
    if (!send) return { ok: !0, api, request, webUrl: webSearchUrl(session.realm, session.league, request) };
    let { search: found, results } = await searchPrices(ctx, preset);
    return {
      ok: !0,
      api,
      request,
      total: found.total,
      inexact: found.inexact ?? !1,
      searchId: found.id,
      webUrl: webSearchUrl(session.realm, session.league, request, found.id),
      results: results.map((r) => ({
        amount: r.priceAmount,
        currency: r.priceCurrency,
        ign: r.ign,
        account: r.accountName,
        status: r.accountStatus,
        relative: r.relativeDate,
        itemLevel: r.itemLevel,
        quality: r.quality,
        level: r.level,
        corrupted: r.corrupted ?? !1,
        hasNote: r.hasNote
      }))
    };
  }
  async function warm(lang = "cmn-Hant") {
    return await ensureData(lang), { ok: !0 };
  }
  async function tradeSearch(realm, league, body) {
    if (!http) return { ok: !1, error: "網路尚未設定" };
    let found = await requestTradeResultList(
      { http, realm, latencySeconds: 0, accountName: "" },
      body,
      league
    );
    return { ok: !0, id: found.id, total: found.total, inexact: found.inexact ?? !1 };
  }
  var statKey = (id) => id.replace(/\|.*$/, "").replace(/^[^.]*\./, "");
  async function tradeListings(realm, league, body, max = 10) {
    if (!http) return { ok: !1, error: "網路尚未設定" };
    let ctx = { http, realm, latencySeconds: 0, accountName: "" }, found = await requestTradeResultList(ctx, body, league), wanted = /* @__PURE__ */ new Set(), groups = body?.query?.stats ?? [];
    for (let g of groups) for (let f of g.filters ?? []) f.id && wanted.add(statKey(f.id));
    let ids = (found.result ?? []).slice(0, Math.max(1, Math.min(20, max))), results = [];
    for (let i = 0; i < ids.length; i += 10) results.push(...await requestResults(ctx, found.id, ids.slice(i, i + 10)));
    return {
      ok: !0,
      id: found.id,
      total: found.total,
      inexact: found.inexact ?? !1,
      results: results.map((r) => {
        let d = r.displayItem, keys = [
          ...d?.enchantMods ?? [],
          ...d?.implicitMods ?? [],
          ...d?.fracturedMods ?? [],
          ...d?.explicitMods ?? [],
          ...d?.craftedMods ?? []
        ].filter((l2) => l2.tradeId && wanted.has(statKey(l2.tradeId))).map((l2) => l2.text);
        return {
          amount: r.priceAmount,
          currency: r.priceCurrency,
          relative: r.relativeDate,
          status: r.accountStatus,
          ign: r.ign,
          itemLevel: r.itemLevel,
          quality: r.quality,
          level: r.level,
          corrupted: r.corrupted ?? !1,
          stack: r.stackSize,
          name: (d?.title ?? []).join(" "),
          keys
        };
      })
    };
  }
  async function leagues(realm, current) {
    if (!http) return { ok: !1, error: "網路尚未設定" };
    let list = await fetchLeagues(http, realm);
    return { ok: !0, leagues: list.map((l2) => l2.id), picked: pickLeague(list, current) };
  }
  var ninjaTables = /* @__PURE__ */ new Map(), ninjaPending = /* @__PURE__ */ new Map(), intlLeague, EXCHANGE_TYPES = [
    "Currency",
    "Fragment",
    "Essence",
    "Fossil",
    "Oil",
    "Resonator",
    "DeliriumOrb",
    "Omen",
    "Tattoo",
    "Runegraft",
    "Thread"
  ], UNIQUE_TYPES = ["UniqueWeapon", "UniqueArmour", "UniqueAccessory", "UniqueJewel", "UniqueFlask", "UniqueMap"];
  function uniqueTypeFor(category) {
    switch (category) {
      case "Flask":
        return "UniqueFlask";
      case "Jewel":
      case "Abyss Jewel":
      case "Cluster Jewel":
        return "UniqueJewel";
      case "Amulet":
      case "Ring":
      case "Belt":
      case "Trinket":
        return "UniqueAccessory";
      case "Map":
        return "UniqueMap";
      case "Helmet":
      case "Body Armour":
      case "Gloves":
      case "Boots":
      case "Shield":
      case "Quiver":
        return "UniqueArmour";
      default:
        return "UniqueWeapon";
    }
  }
  async function ninjaTable(league, type) {
    let key = league + "|" + type, cached = ninjaTables.get(key);
    if (cached && Date.now() - cached.at < 9e5) return cached;
    let running = ninjaPending.get(key);
    if (running) return await running;
    let job = (async () => {
      if (!rawHttp) throw new Error("網路尚未設定");
      let exchange = type === "DivinationCard" || EXCHANGE_TYPES.includes(type), url = exchange ? ninjaExchangeUrl("poe1", league, type) : ninjaItemOverviewUrl("poe1", league, type), res = await rawHttp(url, { headers: { Accept: "application/json" }, timeoutMs: 3e4 });
      if (!res.ok) throw new Error("poe.ninja HTTP " + res.status);
      let doc = JSON.parse(await res.text()), parsed = exchange ? parseExchangeOverview(doc, type) : parseItemOverview(doc, type), prices = {};
      for (let l2 of parsed.lines) {
        let prev = prices[l2.key];
        (!prev || l2.count > prev.n) && (prices[l2.key] = { c: l2.chaos, n: l2.count, lc: l2.lowConfidence, id: l2.detailsId, t: l2.type });
      }
      let table = { at: Date.now(), prices, divineRate: parsed.chaosPerDivine };
      return ninjaTables.set(key, table), table;
    })();
    ninjaPending.set(key, job);
    try {
      return await job;
    } finally {
      ninjaPending.delete(key);
    }
  }
  async function ninjaLeague(realm, league) {
    if (realm !== "tw") return league;
    if (intlLeague && Date.now() - intlLeague.at < 36e5) return intlLeague.id;
    if (!http) throw new Error("網路尚未設定");
    let id = pickLeague(await fetchLeagues(http, "intl"), void 0) ?? "Standard";
    return intlLeague = { at: Date.now(), id }, id;
  }
  async function ninja() {
    if (!session) return { ok: !1, error: "尚未解析物品" };
    let item = session.item, ns = item.info.namespace, name = item.info.refName, types, query = { ns, name };
    if (ns === "UNIQUE") {
      let first = uniqueTypeFor(item.category);
      types = [first, ...UNIQUE_TYPES.filter((t2) => t2 !== first)], item.uniqueBase?.refName && (query.baseType = item.uniqueBase.refName), item.sockets?.linked && (query.links = item.sockets.linked);
    } else if (ns === "GEM")
      types = ["SkillGem"], query.variant = `${item.gemLevel ?? 1}/${item.quality ?? 0}${item.isCorrupted ? "c" : ""}`;
    else if (ns === "DIVINATION_CARD")
      types = ["DivinationCard"];
    else if (ns === "ITEM" && item.category === "Map" && item.mapTier)
      types = ["Map"], query.variant = "T" + item.mapTier;
    else if (ns === "ITEM" && item.rarity === "Normal" && (item.stackSize || item.category === "Currency" || !item.category))
      types = EXCHANGE_TYPES;
    else
      return { ok: !1, skip: !0 };
    let league = await ninjaLeague(session.realm, session.league), divineRate;
    for (let type of types) {
      let table;
      try {
        table = await ninjaTable(league, type);
      } catch {
        continue;
      }
      divineRate = divineRate ?? table.divineRate;
      let hit = lookupPrice(table, query);
      if (!hit) continue;
      if (!divineRate)
        try {
          divineRate = (await ninjaTable(league, "Currency")).divineRate;
        } catch {
        }
      let shown = autoCurrencyPoe1(hit.entry.c, { divineRate });
      return {
        ok: !0,
        league,
        intl: session.realm === "tw",
        chaos: hit.entry.c,
        amount: shown.min,
        currency: shown.currency,
        count: hit.entry.n,
        lowConfidence: hit.entry.lc,
        url: ninjaDetailsUrl("poe1", league, hit, query)
      };
    }
    return { ok: !1, notFound: !0, league };
  }
  async function ninjaMany(realm, league, list) {
    let ninjaLg = await ninjaLeague(realm, league), divineRate;
    try {
      divineRate = (await ninjaTable(ninjaLg, "Currency")).divineRate;
    } catch {
    }
    let out = [];
    for (let item of list) {
      let types;
      if (item.ns === "UNIQUE") types = UNIQUE_TYPES;
      else if (item.ns === "DIVINATION_CARD") types = ["DivinationCard"];
      else if (item.ns === "ITEM") types = EXCHANGE_TYPES;
      else {
        out.push({ chaos: null });
        continue;
      }
      let found = { chaos: null };
      for (let type of types) {
        let table;
        try {
          table = await ninjaTable(ninjaLg, type);
        } catch {
          continue;
        }
        let hit = lookupPrice(table, { ns: item.ns, name: item.name });
        if (hit) {
          found = { chaos: hit.entry.c, lowConfidence: hit.entry.lc };
          break;
        }
      }
      out.push(found);
    }
    return { ok: !0, league: ninjaLg, intl: realm === "tw", divineRate: divineRate ?? null, prices: out };
  }
  function resetSessions() {
    resetTradeSessions();
  }
  return __toCommonJS(entry_exports);
})();
