(function (root) {
    "use strict";

    var MAGIC_HEADER = "MyTestX";
    var HEADER_MAGIC_BYTES = 14;

    var TASK_TYPE_SINGLE = 1;
    var TASK_TYPE_MULTIPLE = 2;
    var TASK_TYPE_ORDER = 3;
    var TASK_TYPE_COLLATION = 4;
    var TASK_TYPE_TRUE_FALSE = 5;
    var TASK_TYPE_ENTER_NUM = 6;
    var TASK_TYPE_ENTER_TEXT = 7;
    var TASK_TYPE_IMAGE_POINT = 8;
    var TASK_TYPE_WORD = 9;

    var START_KEY = 123456789;
    var MAGIC_CONST = 777;
    var CRYPT_C1 = Math.floor(START_KEY / MAGIC_CONST) & 0xFFFF;
    var CRYPT_C2 = (START_KEY ^ MAGIC_CONST) & 0xFFFF;
    var CRYPT_INITIAL_KEY = START_KEY & MAGIC_CONST;

    // Явная таблица Windows-1251 (0x80..0xFF) для совместимости с любыми версиями Safari/iOS
    var CP1251_HIGH = [
        0x0402, 0x0403, 0x201A, 0x0453, 0x201E, 0x2026, 0x2020, 0x2021,
        0x20AC, 0x2030, 0x0409, 0x2039, 0x040A, 0x040C, 0x040B, 0x040F,
        0x0452, 0x2018, 0x2019, 0x201C, 0x201D, 0x2022, 0x2013, 0x2014,
        0x0020, 0x2122, 0x0459, 0x203A, 0x045A, 0x045C, 0x045B, 0x045F,
        0x00A0, 0x040E, 0x045E, 0x0408, 0x00A4, 0x0490, 0x00A6, 0x00A7,
        0x0401, 0x00A9, 0x0404, 0x00AB, 0x00AC, 0x00AD, 0x00AE, 0x0407,
        0x00B0, 0x00B1, 0x0406, 0x0456, 0x0491, 0x00B5, 0x00B6, 0x00B7,
        0x0451, 0x2116, 0x0454, 0x00BB, 0x0458, 0x0405, 0x0455, 0x0457,
        0x0410, 0x0411, 0x0412, 0x0413, 0x0414, 0x0415, 0x0416, 0x0417,
        0x0418, 0x0419, 0x041A, 0x041B, 0x041C, 0x041D, 0x041E, 0x041F,
        0x0420, 0x0421, 0x0422, 0x0423, 0x0424, 0x0425, 0x0426, 0x0427,
        0x0428, 0x0429, 0x042A, 0x042B, 0x042C, 0x042D, 0x042E, 0x042F,
        0x0430, 0x0431, 0x0432, 0x0433, 0x0434, 0x0435, 0x0436, 0x0437,
        0x0438, 0x0439, 0x043A, 0x043B, 0x043C, 0x043D, 0x043E, 0x043F,
        0x0440, 0x0441, 0x0442, 0x0443, 0x0444, 0x0445, 0x0446, 0x0447,
        0x0448, 0x0449, 0x044A, 0x044B, 0x044C, 0x044D, 0x044E, 0x044F
    ];

    function decodeCp1251(bytes) {
        var out = "";
        for (var i = 0; i < bytes.length; i++) {
            var b = bytes[i] & 0xFF;
            if (b < 0x80) {
                out += String.fromCharCode(b);
            } else {
                out += String.fromCharCode(CP1251_HIGH[b - 0x80]);
            }
        }
        return out;
    }

    function decodeUtf16Le(bytes, offset, byteLength) {
        var charCount = Math.floor(byteLength / 2);
        if (charCount <= 0) return "";
        var chunks = [];
        var codes = [];
        for (var i = 0; i < charCount; i++) {
            var idx = offset + i * 2;
            codes.push(bytes[idx] | (bytes[idx + 1] << 8));
            if (codes.length >= 4096) {
                chunks.push(String.fromCharCode.apply(null, codes));
                codes.length = 0;
            }
        }
        if (codes.length > 0) {
            chunks.push(String.fromCharCode.apply(null, codes));
        }
        return chunks.join("");
    }

    function decryptMtf(raw, maxBytes) {
        var limit = typeof maxBytes === "number" ? Math.min(raw.length, maxBytes) : raw.length;
        var out = new Uint8Array(limit);
        var key = CRYPT_INITIAL_KEY;
        for (var i = 0; i < limit; i++) {
            var keyLo = key & 0xFF;
            var plain = (raw[i] ^ keyLo) & 0xFF;
            out[i] = plain;
            var t = (plain + keyLo) & 0xFF;
            key = (Math.imul(t, CRYPT_C1) + CRYPT_C2) & 0xFFFF;
        }
        return out;
    }

    function isMtfSignature(raw) {
        if (!raw || raw.length < HEADER_MAGIC_BYTES) return false;
        var head = decryptMtf(raw, HEADER_MAGIC_BYTES);
        return decodeUtf16Le(head, 0, HEADER_MAGIC_BYTES) === MAGIC_HEADER;
    }

    // Чистый JS RFC 1951 Inflate (фолбэк для iOS Safari < 16.4 без DecompressionStream)
    var CL_ORDER = [16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15];
    var LEN_BASE = [
        3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31,
        35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258
    ];
    var LEN_EXTRA = [
        0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2,
        3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0
    ];
    var DIST_BASE = [
        1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193,
        257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577
    ];
    var DIST_EXTRA = [
        0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6,
        7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13
    ];

    function buildHuffmanTable(lengths) {
        var maxBits = 0;
        var counts = new Int32Array(16);
        for (var i = 0; i < lengths.length; i++) {
            var len = lengths[i];
            if (len > 0) {
                counts[len]++;
                if (len > maxBits) maxBits = len;
            }
        }
        if (maxBits === 0) {
            return { maxBits: 0, counts: counts, symbols: new Int32Array(0) };
        }
        var offsets = new Int32Array(16);
        var sum = 0;
        for (var b = 1; b <= maxBits; b++) {
            offsets[b] = sum;
            sum += counts[b];
        }
        var symbols = new Int32Array(sum);
        for (var s = 0; s < lengths.length; s++) {
            var l = lengths[s];
            if (l > 0) {
                symbols[offsets[l]++] = s;
            }
        }
        return { maxBits: maxBits, counts: counts, symbols: symbols };
    }

    var FIXED_LIT_TABLE = (function () {
        var lens = new Uint8Array(288);
        var i;
        for (i = 0; i <= 143; i++) lens[i] = 8;
        for (i = 144; i <= 255; i++) lens[i] = 9;
        for (i = 256; i <= 279; i++) lens[i] = 7;
        for (i = 280; i <= 287; i++) lens[i] = 8;
        return buildHuffmanTable(lens);
    })();

    var FIXED_DIST_TABLE = (function () {
        var lens = new Uint8Array(32);
        for (var i = 0; i < 32; i++) lens[i] = 5;
        return buildHuffmanTable(lens);
    })();

    function inflateRawDeflate(src, startOffset, endOffset) {
        var bytePos = startOffset;
        var bitBuf = 0;
        var bitCnt = 0;

        function ensureBits(n) {
            while (bitCnt < n) {
                if (bytePos >= endOffset) {
                    throw new Error("Повреждённые сжатые данные файла");
                }
                bitBuf |= (src[bytePos++] & 0xFF) << bitCnt;
                bitCnt += 8;
            }
        }

        function readBits(n) {
            if (n === 0) return 0;
            ensureBits(n);
            var val = bitBuf & ((1 << n) - 1);
            bitBuf >>>= n;
            bitCnt -= n;
            return val;
        }

        function alignToByte() {
            bitBuf = 0;
            bitCnt = 0;
        }

        function decodeSym(table) {
            var code = 0;
            var first = 0;
            var index = 0;
            for (var len = 1; len <= table.maxBits; len++) {
                code |= readBits(1);
                var count = table.counts[len];
                if (code - count < first) {
                    return table.symbols[index + (code - first)];
                }
                index += count;
                first += count;
                first <<= 1;
                code <<= 1;
            }
            throw new Error("Ошибка распаковки таблицы Хаффмана");
        }

        var outCap = Math.max(4096, (endOffset - startOffset) * 4);
        var out = new Uint8Array(outCap);
        var outLen = 0;

        function grow(extra) {
            if (outLen + extra <= out.length) return;
            var nextCap = out.length * 2;
            while (nextCap < outLen + extra) nextCap *= 2;
            var next = new Uint8Array(nextCap);
            next.set(out.subarray(0, outLen));
            out = next;
        }

        var bfinal = 0;
        do {
            bfinal = readBits(1);
            var btype = readBits(2);
            if (btype === 0) {
                alignToByte();
                if (bytePos + 4 > endOffset) {
                    throw new Error("Некорректный несжатый блок данных");
                }
                var len = src[bytePos] | (src[bytePos + 1] << 8);
                var nlen = src[bytePos + 2] | (src[bytePos + 3] << 8);
                bytePos += 4;
                if (((len ^ 0xFFFF) & 0xFFFF) !== nlen || bytePos + len > endOffset) {
                    throw new Error("Контрольная сумма несжатого блока не совпадает");
                }
                grow(len);
                out.set(src.subarray(bytePos, bytePos + len), outLen);
                bytePos += len;
                outLen += len;
            } else if (btype === 1 || btype === 2) {
                var litTable;
                var distTable;
                if (btype === 1) {
                    litTable = FIXED_LIT_TABLE;
                    distTable = FIXED_DIST_TABLE;
                } else {
                    var hlit = readBits(5) + 257;
                    var hdist = readBits(5) + 1;
                    var hclen = readBits(4) + 4;
                    var clLens = new Uint8Array(19);
                    for (var c = 0; c < hclen; c++) {
                        clLens[CL_ORDER[c]] = readBits(3);
                    }
                    var clTable = buildHuffmanTable(clLens);
                    var allLens = new Uint8Array(hlit + hdist);
                    var idx = 0;
                    while (idx < allLens.length) {
                        var sym = decodeSym(clTable);
                        if (sym < 16) {
                            allLens[idx++] = sym;
                        } else if (sym === 16) {
                            if (idx === 0) throw new Error("Некорректный повтор длины кода");
                            var rep16 = 3 + readBits(2);
                            var prev = allLens[idx - 1];
                            while (rep16-- > 0 && idx < allLens.length) allLens[idx++] = prev;
                        } else if (sym === 17) {
                            var rep17 = 3 + readBits(3);
                            while (rep17-- > 0 && idx < allLens.length) allLens[idx++] = 0;
                        } else {
                            var rep18 = 11 + readBits(7);
                            while (rep18-- > 0 && idx < allLens.length) allLens[idx++] = 0;
                        }
                    }
                    litTable = buildHuffmanTable(allLens.subarray(0, hlit));
                    distTable = buildHuffmanTable(allLens.subarray(hlit));
                }

                while (true) {
                    var val = decodeSym(litTable);
                    if (val < 256) {
                        grow(1);
                        out[outLen++] = val;
                    } else if (val === 256) {
                        break;
                    } else {
                        var lIdx = val - 257;
                        if (lIdx < 0 || lIdx >= LEN_BASE.length) {
                            throw new Error("Некорректный код длины при распаковке");
                        }
                        var copyLen = LEN_BASE[lIdx] + readBits(LEN_EXTRA[lIdx]);
                        var dSym = decodeSym(distTable);
                        if (dSym < 0 || dSym >= DIST_BASE.length) {
                            throw new Error("Некорректный код смещения при распаковке");
                        }
                        var dist = DIST_BASE[dSym] + readBits(DIST_EXTRA[dSym]);
                        if (dist > outLen) {
                            throw new Error("Смещение выходит за пределы буфера распаковки");
                        }
                        grow(copyLen);
                        for (var k = 0; k < copyLen; k++) {
                            out[outLen] = out[outLen - dist];
                            outLen++;
                        }
                    }
                }
            } else {
                throw new Error("Неизвестный тип сжатия потока");
            }
        } while (!bfinal);

        return out.subarray(0, outLen);
    }

    async function inflateZlib(decrypted, offset, forcePureJs) {
        if (offset + 6 >= decrypted.length) {
            throw new Error("Сжатое содержимое файла отсутствует");
        }
        var cmf = decrypted[offset] & 0xFF;
        var flg = decrypted[offset + 1] & 0xFF;
        if ((cmf & 0x0F) !== 8 || ((cmf * 256 + flg) % 31) !== 0) {
            throw new Error("Некорректный заголовок сжатых данных файла");
        }

        if (!forcePureJs && typeof root.DecompressionStream === "function" && typeof root.Response === "function") {
            try {
                var zlibSlice = decrypted.subarray(offset);
                var ds = new root.DecompressionStream("deflate");
                var stream = new root.Blob([zlibSlice]).stream().pipeThrough(ds);
                var ab = await new root.Response(stream).arrayBuffer();
                return new Uint8Array(ab);
            } catch (e) {
                // На старых/нестандартных WebKit сборках переходим к встроенному RFC 1951 Inflate
            }
        }

        var rawStart = offset + 2;
        if ((flg & 0x20) !== 0) {
            rawStart += 4;
        }
        return inflateRawDeflate(decrypted, rawStart, decrypted.length);
    }

    function MtfBinaryReader(data) {
        this.data = data;
        this.view = new DataView(data.buffer, data.byteOffset, data.byteLength);
        this.pos = 0;
    }

    MtfBinaryReader.prototype.remaining = function () {
        return this.data.length - this.pos;
    };

    MtfBinaryReader.prototype.skip = function (bytes) {
        if (bytes < 0 || this.pos + bytes > this.data.length) {
            throw new Error("Выход за пределы данных при чтении файла");
        }
        this.pos += bytes;
    };

    MtfBinaryReader.prototype.readUInt8 = function () {
        if (this.pos >= this.data.length) {
            throw new Error("Неожиданный конец файла при чтении байта");
        }
        return this.data[this.pos++] & 0xFF;
    };

    MtfBinaryReader.prototype.readInt32 = function () {
        if (this.pos + 4 > this.data.length) {
            throw new Error("Неожиданный конец файла при чтении числа");
        }
        var v = this.view.getInt32(this.pos, true);
        this.pos += 4;
        return v;
    };

    MtfBinaryReader.prototype.readDouble = function () {
        if (this.pos + 8 > this.data.length) {
            throw new Error("Неожиданный конец файла при чтении дробного числа");
        }
        var v = this.view.getFloat64(this.pos, true);
        this.pos += 8;
        return v;
    };

    MtfBinaryReader.prototype.readBytes = function (count) {
        if (count < 0 || this.pos + count > this.data.length) {
            throw new Error("Некорректный размер вложенного блока");
        }
        var slice = this.data.subarray(this.pos, this.pos + count);
        this.pos += count;
        return slice;
    };

    MtfBinaryReader.prototype.readUtf16String = function () {
        var charLen = this.readInt32();
        if (charLen === 0) return "";
        if (charLen < 0 || this.pos + charLen * 2 > this.data.length) {
            throw new Error("Некорректная длина строки в файле");
        }
        var str = decodeUtf16Le(this.data, this.pos, charLen * 2);
        this.pos += charLen * 2;
        return str;
    };

    var SKIP_GROUP_REGEX = /^\{\\(?:\\\*\\|fonttbl|colortbl|stylesheet|info|pict|object|header|footer)\b/;
    var CONTROL_WORD_REGEX = /^([a-zA-Z]+)(-?\d+)? ?/;
    var HTML_TAG_REGEX = /<[^>]+>/g;
    var MULTI_NEWLINE_REGEX = /\n{3,}/g;

    function rtfToPlainText(rtf) {
        var out = "";
        var pending = [];
        var depth = 0;
        var skipDepth = -1;

        function flushPending() {
            if (pending.length > 0) {
                out += decodeCp1251(pending);
                pending.length = 0;
            }
        }

        var i = 0;
        while (i < rtf.length) {
            var ch = rtf.charAt(i);
            if (ch === "{") {
                flushPending();
                depth++;
                if (skipDepth === -1) {
                    var slice = rtf.slice(i, Math.min(rtf.length, i + 24));
                    if (SKIP_GROUP_REGEX.test(slice)) {
                        skipDepth = depth;
                    }
                }
                i++;
            } else if (ch === "}") {
                flushPending();
                if (depth === skipDepth) skipDepth = -1;
                depth--;
                i++;
            } else if (ch === "\r" || ch === "\n") {
                i++;
            } else if (ch === "\\") {
                if (skipDepth !== -1) {
                    i++;
                    continue;
                }
                if (i + 1 >= rtf.length) {
                    i++;
                    continue;
                }
                var next = rtf.charAt(i + 1);
                if (next === "'" && i + 3 < rtf.length) {
                    var hexStr = rtf.slice(i + 2, i + 4);
                    var hex = parseInt(hexStr, 16);
                    if (!isNaN(hex) && /^[0-9a-fA-F]{2}$/.test(hexStr)) {
                        pending.push(hex);
                        i += 4;
                        continue;
                    }
                }
                flushPending();
                if (next === "\\" || next === "{" || next === "}") {
                    out += next;
                    i += 2;
                } else if (next === "~") {
                    out += " ";
                    i += 2;
                } else if (next === "_") {
                    out += "-";
                    i += 2;
                } else if (next === "*") {
                    i += 2;
                } else {
                    var match = CONTROL_WORD_REGEX.exec(rtf.slice(i + 1));
                    if (match) {
                        var word = match[1];
                        var param = match[2] ? parseInt(match[2], 10) : null;
                        i += 1 + match[0].length;
                        if (word === "par" || word === "line") {
                            out += "\n";
                        } else if (word === "tab") {
                            out += "\t";
                        } else if (word === "u" && param !== null && !isNaN(param)) {
                            var code = param < 0 ? param + 65536 : param;
                            out += String.fromCharCode(code);
                            if (i < rtf.length && rtf.charAt(i) === "?") {
                                i++;
                            }
                        }
                    } else {
                        i += 2;
                    }
                }
            } else {
                if (skipDepth === -1) {
                    flushPending();
                    out += ch;
                }
                i++;
            }
        }
        flushPending();
        return out.replace(MULTI_NEWLINE_REGEX, "\n\n").trim();
    }

    function cleanText(input) {
        var str = String(input || "");
        var trimmed = str.trim();
        if (!trimmed) return "";
        if (/^\{\\rtf/i.test(trimmed)) {
            return rtfToPlainText(str);
        }
        if (trimmed.indexOf("<") >= 0 && trimmed.indexOf(">") >= 0 &&
            /(?:<p\b|<br\b|<html\b|<span\b)/i.test(trimmed)) {
            return trimmed
                .replace(/<br\s*\/?>/gi, "\n")
                .replace(/<\/p>/gi, "\n")
                .replace(HTML_TAG_REGEX, "")
                .replace(/&nbsp;/g, " ")
                .replace(/&lt;/g, "<")
                .replace(/&gt;/g, ">")
                .replace(/&amp;/g, "&")
                .replace(/&quot;/g, "\"")
                .replace(MULTI_NEWLINE_REGEX, "\n\n")
                .trim();
        }
        return trimmed;
    }

    function guessImageMime(fileName) {
        var ext = String(fileName || "").split(".").pop().toLowerCase();
        if (ext === "png") return "image/png";
        if (ext === "webp") return "image/webp";
        if (ext === "gif") return "image/gif";
        if (ext === "svg") return "image/svg+xml";
        if (ext === "bmp") return "image/bmp";
        return "image/jpeg";
    }

    function uint8ToBase64(bytes) {
        var binary = "";
        var chunkSize = 0x8000;
        for (var i = 0; i < bytes.length; i += chunkSize) {
            binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunkSize));
        }
        return root.btoa(binary);
    }

    function resolveGradeScale(criteria) {
        var g5 = criteria[5];
        var g4 = criteria[4];
        var g3 = criteria[3];
        if (typeof g5 === "number" && typeof g4 === "number" && typeof g3 === "number" &&
            g5 > g4 && g4 > g3 && g3 > 0) {
            return {
                grade5MinPercent: g5,
                grade4MinPercent: g4,
                grade3MinPercent: g3
            };
        }
        return {
            grade5MinPercent: 85,
            grade4MinPercent: 70,
            grade3MinPercent: 55
        };
    }

    function sanitizeMediaKey(originalName) {
        return String(originalName || "").split("/").pop().split("\\").pop().trim();
    }

    async function parseMtfBytes(rawBytes, fileName, options) {
        var opts = options || {};
        if (!rawBytes || rawBytes.length < HEADER_MAGIC_BYTES + 8) {
            throw new Error("Файл повреждён или слишком мал для формата теста (.mtf)");
        }

        var decrypted = decryptMtf(rawBytes);
        var magic = decodeUtf16Le(decrypted, 0, HEADER_MAGIC_BYTES);
        if (magic !== MAGIC_HEADER) {
            throw new Error("Неверная подпись файла теста (.mtf)");
        }

        var headerView = new DataView(decrypted.buffer, decrypted.byteOffset, decrypted.byteLength);
        var versionLen = headerView.getInt32(HEADER_MAGIC_BYTES, true);
        var zlibStart = HEADER_MAGIC_BYTES + 4 + versionLen * 2;
        if (versionLen < 1 || versionLen > 64 || zlibStart >= decrypted.length) {
            throw new Error("Некорректный заголовок версии файла теста");
        }
        var formatVersion = decodeUtf16Le(decrypted, HEADER_MAGIC_BYTES + 4, versionLen * 2);

        var warnings = [];
        if (formatVersion.indexOf("10.") !== 0) {
            warnings.push("Нестандартная версия файла (" + formatVersion + "), выполнена попытка совместимого чтения");
        }

        var inflated = await inflateZlib(decrypted, zlibStart, Boolean(opts.forcePureJsInflate));
        var reader = new MtfBinaryReader(inflated);

        // 1. Заголовок TTest
        var title = cleanText(reader.readUtf16String());
        reader.readUtf16String(); // author
        reader.readUtf16String(); // field18
        var description = cleanText(reader.readUtf16String());
        reader.readUtf16String(); // email
        reader.readUInt8();
        reader.readUtf16String(); // field24
        reader.readUInt8();
        reader.readUInt8();
        reader.readInt32();
        reader.readInt32();
        reader.readInt32();
        for (var b = 0; b < 12; b++) reader.readUInt8();
        reader.readInt32();
        reader.readInt32();
        reader.readInt32();
        reader.readDouble();
        reader.readDouble();

        var passwordEdit = reader.readUtf16String();
        reader.readUtf16String(); // passwordOpen
        reader.readUtf16String(); // passwordRun
        reader.readUtf16String(); // passwordRes

        if (passwordEdit.length > 0) {
            throw new Error("Файл защищён паролем редактирования и не может быть открыт. Снимите пароль в исходной программе.");
        }

        var critCount = reader.readInt32();
        var criteriaByGrade = {};
        if (critCount >= 0 && critCount <= 100) {
            for (var c = 0; c < critCount; c++) {
                var gradeVal = reader.readInt32();
                var minPercent = reader.readInt32();
                reader.readUtf16String(); // label
                if (gradeVal >= 2 && gradeVal <= 5 && minPercent >= 0 && minPercent <= 100) {
                    criteriaByGrade[gradeVal] = minPercent;
                }
            }
        }

        reader.readUInt8();
        reader.readDouble();
        reader.readDouble();
        reader.readUtf16String();

        var extraCount = reader.readInt32();
        if (extraCount >= 0 && extraCount <= 500) {
            for (var ex = 0; ex < extraCount; ex++) {
                reader.readInt32();
                reader.readUtf16String();
                reader.readUtf16String();
                reader.readInt32();
                reader.readUInt8();
            }
        }

        reader.readUInt8();
        for (var f = 0; f < 5; f++) {
            reader.readInt32();
            reader.readUInt8();
        }

        // 2. Список заданий TTask
        var taskCount = reader.readInt32();
        if (taskCount < 0 || taskCount > 50000) {
            throw new Error("Некорректное количество вопросов в файле");
        }

        var parsedTasks = [];
        for (var idx = 0; idx < taskCount; idx++) {
            var taskType = reader.readUInt8();
            var textCount = reader.readInt32();
            var textParts = [];
            for (var tp = 0; tp < textCount; tp++) {
                textParts.push(cleanText(reader.readUtf16String()));
            }
            var imageRef = reader.readUtf16String().trim();
            reader.readUtf16String(); // mediaRef
            var score = Math.max(1, reader.readInt32());
            reader.readInt32(); // timeLimit
            var prologue = cleanText(reader.readUtf16String());
            reader.readUtf16String(); // promptText
            reader.readInt32(); // scorePenalty
            var explanation = cleanText(reader.readUtf16String());
            reader.readInt32(); // groupIndex
            reader.readUInt8(); // isAllowRandom

            var variants = [];
            var answers = [];
            var variants2 = [];
            var numberRanges = [];
            var textAnswer = "";

            if (taskType >= 1 && taskType <= 5) {
                var vCount = reader.readInt32();
                for (var vi = 0; vi < vCount; vi++) {
                    variants.push(cleanText(reader.readUtf16String()));
                }
                var aCount = reader.readInt32();
                for (var ai = 0; ai < aCount; ai++) {
                    answers.push(reader.readInt32());
                }
                if (taskType === TASK_TYPE_COLLATION) {
                    var v2Count = reader.readInt32();
                    for (var v2i = 0; v2i < v2Count; v2i++) {
                        variants2.push(cleanText(reader.readUtf16String()));
                    }
                }
            } else if (taskType === TASK_TYPE_ENTER_NUM) {
                var numCount = reader.readUInt8();
                for (var ni = 0; ni < numCount; ni++) {
                    var minVal = reader.readDouble();
                    var maxVal = reader.readDouble();
                    reader.readUtf16String(); // label
                    numberRanges.push({
                        min: Math.min(minVal, maxVal),
                        max: Math.max(minVal, maxVal)
                    });
                }
                reader.readUInt8();
            } else if (taskType === TASK_TYPE_ENTER_TEXT) {
                textAnswer = cleanText(reader.readUtf16String());
                reader.readUInt8();
                reader.readUInt8();
            } else if (taskType === TASK_TYPE_IMAGE_POINT) {
                var polyCount = reader.readInt32();
                for (var pi = 0; pi < polyCount; pi++) {
                    var pts = reader.readInt32();
                    reader.skip(pts * 8);
                }
            } else if (taskType === TASK_TYPE_WORD) {
                reader.readUtf16String();
            }

            reader.readInt32();
            reader.readUInt8();

            var promptChunks = [];
            if (prologue) promptChunks.push(prologue);
            for (var p = 0; p < textParts.length; p++) {
                if (textParts[p]) promptChunks.push(textParts[p]);
            }

            parsedTasks.push({
                number: idx + 1,
                taskType: taskType,
                questionText: promptChunks.join("\n").trim(),
                imageFileName: imageRef || null,
                score: score,
                explanation: explanation || null,
                variants: variants,
                answers: answers,
                variants2: variants2,
                numberRanges: numberRanges,
                textAnswer: textAnswer
            });
        }

        // 3. Встроенные медиафайлы
        var mediaMap = {};
        var savedMediaByOriginalName = {};
        if (reader.remaining() >= 4) {
            var fileCount = reader.readInt32();
            if (fileCount >= 1 && fileCount <= 10000) {
                for (var fi = 0; fi < fileCount; fi++) {
                    var originalName = reader.readUtf16String();
                    var fileSize = reader.readInt32();
                    if (fileSize >= 0 && fileSize <= reader.remaining()) {
                        var fileBytes = reader.readBytes(fileSize);
                        if (originalName.trim() && fileBytes.length > 0) {
                            var safeKey = sanitizeMediaKey(originalName);
                            if (safeKey && safeKey.indexOf("..") < 0) {
                                mediaMap[safeKey] = "data:" + guessImageMime(safeKey) + ";base64," + uint8ToBase64(fileBytes);
                                savedMediaByOriginalName[originalName] = safeKey;
                                savedMediaByOriginalName[safeKey] = safeKey;
                            }
                        }
                    }
                }
            }
        }

        // 4. Преобразование в модель приложения
        var idSuffix = Math.random().toString(36).slice(2, 8);
        var questions = [];
        for (var ti = 0; ti < parsedTasks.length; ti++) {
            var task = parsedTasks[ti];
            var mediaName = null;
            if (task.imageFileName) {
                mediaName = savedMediaByOriginalName[task.imageFileName] ||
                    savedMediaByOriginalName[sanitizeMediaKey(task.imageFileName)] ||
                    null;
            }
            var qId = "q_" + task.number + "_" + idSuffix;

            if (task.taskType === TASK_TYPE_SINGLE || task.taskType === TASK_TYPE_MULTIPLE) {
                var choiceOpts = [];
                for (var oi = 0; oi < task.variants.length; oi++) {
                    var vText = task.variants[oi];
                    if (!vText) continue;
                    choiceOpts.push({
                        id: qId + "_opt_" + (oi + 1),
                        text: vText,
                        isCorrect: (task.answers[oi] || 0) > 0,
                        pinToBottom: false
                    });
                }
                questions.push({
                    id: qId,
                    type: task.taskType === TASK_TYPE_SINGLE ? "SINGLE_CHOICE" : "MULTIPLE_CHOICE",
                    text: task.questionText,
                    rephrasedVariants: [],
                    mediaFileName: mediaName,
                    pool: "BOTH",
                    points: task.score,
                    options: choiceOpts,
                    correctTextAnswers: [],
                    autoSynonyms: [],
                    numberRange: null,
                    matchingPairs: [],
                    explanation: task.explanation
                });
            } else if (task.taskType === TASK_TYPE_ORDER) {
                var ordItems = [];
                for (var ri = 0; ri < task.variants.length; ri++) {
                    var oText = task.variants[ri];
                    if (!oText) continue;
                    var pos = task.answers[ri] > 0 ? task.answers[ri] : (ri + 1);
                    ordItems.push({ pos: pos, text: oText });
                }
                ordItems.sort(function (a, b) { return a.pos - b.pos; });
                var ordOpts = ordItems.map(function (item, sortedIdx) {
                    return {
                        id: qId + "_ord_" + (sortedIdx + 1),
                        text: item.text,
                        isCorrect: true,
                        pinToBottom: false
                    };
                });
                questions.push({
                    id: qId,
                    type: "ORDERING",
                    text: task.questionText,
                    rephrasedVariants: [],
                    mediaFileName: mediaName,
                    pool: "BOTH",
                    points: task.score,
                    options: ordOpts,
                    correctTextAnswers: [],
                    autoSynonyms: [],
                    numberRange: null,
                    matchingPairs: [],
                    explanation: task.explanation
                });
            } else if (task.taskType === TASK_TYPE_COLLATION) {
                var pairs = [];
                for (var li = 0; li < task.variants.length; li++) {
                    var leftText = task.variants[li];
                    if (!leftText) continue;
                    var targetIdx = (task.answers[li] || 0) - 1;
                    var rightText = (targetIdx >= 0 && targetIdx < task.variants2.length)
                        ? (task.variants2[targetIdx] || "")
                        : "";
                    if (!rightText) continue;
                    pairs.push({
                        id: qId + "_pair_" + (li + 1),
                        left: leftText,
                        right: rightText
                    });
                }
                questions.push({
                    id: qId,
                    type: "MATCHING",
                    text: task.questionText,
                    rephrasedVariants: [],
                    mediaFileName: mediaName,
                    pool: "BOTH",
                    points: task.score,
                    options: [],
                    correctTextAnswers: [],
                    autoSynonyms: [],
                    numberRange: null,
                    matchingPairs: pairs,
                    explanation: task.explanation
                });
            } else if (task.taskType === TASK_TYPE_TRUE_FALSE) {
                var activeEntries = [];
                for (var tfi = 0; tfi < task.variants.length; tfi++) {
                    if (!task.variants[tfi]) continue;
                    activeEntries.push({
                        index: tfi,
                        text: task.variants[tfi],
                        flag: task.answers[tfi] || 0
                    });
                }
                if (activeEntries.length === 1) {
                    var entry = activeEntries[0];
                    var fullText = [task.questionText, entry.text].filter(Boolean).join("\n");
                    questions.push({
                        id: qId,
                        type: "SINGLE_CHOICE",
                        text: fullText,
                        rephrasedVariants: [],
                        mediaFileName: mediaName,
                        pool: "BOTH",
                        points: task.score,
                        options: [
                            { id: qId + "_yes", text: "Верно", isCorrect: entry.flag === 1, pinToBottom: false },
                            { id: qId + "_no", text: "Неверно", isCorrect: entry.flag === 2, pinToBottom: false }
                        ],
                        correctTextAnswers: [],
                        autoSynonyms: [],
                        numberRange: null,
                        matchingPairs: [],
                        explanation: task.explanation
                    });
                } else {
                    var tfOpts = activeEntries.map(function (item) {
                        return {
                            id: qId + "_tf_" + (item.index + 1),
                            text: item.text,
                            isCorrect: item.flag === 1,
                            pinToBottom: false
                        };
                    });
                    questions.push({
                        id: qId,
                        type: "MULTIPLE_CHOICE",
                        text: task.questionText,
                        rephrasedVariants: [],
                        mediaFileName: mediaName,
                        pool: "BOTH",
                        points: task.score,
                        options: tfOpts,
                        correctTextAnswers: [],
                        autoSynonyms: [],
                        numberRange: null,
                        matchingPairs: [],
                        explanation: task.explanation
                    });
                }
            } else if (task.taskType === TASK_TYPE_ENTER_NUM) {
                if (task.numberRanges.length > 1) {
                    warnings.push("Вопрос " + task.number + ": использован первый числовой диапазон");
                }
                questions.push({
                    id: qId,
                    type: "NUMBER_INPUT",
                    text: task.questionText,
                    rephrasedVariants: [],
                    mediaFileName: mediaName,
                    pool: "BOTH",
                    points: task.score,
                    options: [],
                    correctTextAnswers: [],
                    autoSynonyms: [],
                    numberRange: task.numberRanges[0] || null,
                    matchingPairs: [],
                    explanation: task.explanation
                });
            } else if (task.taskType === TASK_TYPE_ENTER_TEXT) {
                var answersList = task.textAnswer
                    .split(/[;\n]/)
                    .map(function (s) { return s.trim(); })
                    .filter(Boolean);
                questions.push({
                    id: qId,
                    type: "TEXT_INPUT",
                    text: task.questionText,
                    rephrasedVariants: [],
                    mediaFileName: mediaName,
                    pool: "BOTH",
                    points: task.score,
                    options: [],
                    correctTextAnswers: answersList,
                    autoSynonyms: [],
                    numberRange: null,
                    matchingPairs: [],
                    explanation: task.explanation
                });
            } else {
                warnings.push("Вопрос " + task.number + " пропущен: неподдерживаемый тип задания (" + task.taskType + ")");
            }
        }

        if (!questions.length) {
            throw new Error("В файле не найдены вопросы подходящего формата");
        }

        var cleanFileTitle = String(fileName || "").replace(/\.mtf$/i, "") || "Тест";
        var now = Date.now();
        return {
            test: {
                id: "test_" + Math.random().toString(36).slice(2, 10) + "_" + now.toString(36),
                title: title || cleanFileTitle,
                subject: "Самоподготовка",
                description: description,
                settings: {
                    mode: "FREE",
                    timeLimitSeconds: null,
                    questionLimit: null,
                    shuffleQuestions: true,
                    shuffleAnswers: true,
                    allowTypos: true,
                    useRephrasedQuestions: false,
                    gradeScale: resolveGradeScale(criteriaByGrade)
                },
                questions: questions,
                createdAt: now,
                updatedAt: now
            },
            mediaMap: mediaMap,
            warnings: warnings
        };
    }

    var api = {
        isMtfSignature: isMtfSignature,
        parseMtfBytes: parseMtfBytes,
        cleanText: cleanText,
        inflateZlib: inflateZlib,
        decryptMtf: decryptMtf
    };

    root.SusmuMtfParser = api;
    if (typeof module !== "undefined" && module.exports) {
        module.exports = api;
    }
})(typeof window !== "undefined" ? window : globalThis);
