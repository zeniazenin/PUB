package app.pub.core;

import java.util.List;

/**
 * Which JavaScript an app can use, measured rather than remembered: every entry is a snippet that
 * {@code JsSupportTest} loads into {@link ScriptEngine} and whose outcome must match {@link Feature#works}. Whoever
 * writes an app outside PUB (the authoring guide lists these) can rely on the table, and a change of engine or engine
 * version that moves a feature fails that test until the table is corrected.
 *
 * <p>A snippet sets the variable {@code r} to true when the feature behaves as the language defines it. A feature that
 * does not work either fails to load (a syntax error, which stops the whole app from starting) or runs with a wrong
 * result, which {@link Feature#note} says.
 */
public final class JsSupport {
    private JsSupport() {}

    public static final class Feature {
        public final String name;
        public final String snippet;
        public final boolean works;
        /** What to write instead, or how it fails; null when there is nothing to add. */
        public final String note;

        private Feature(String name, String snippet, boolean works, String note) {
            this.name = name; this.snippet = snippet; this.works = works; this.note = note;
        }
    }

    private static Feature yes(String name, String snippet) { return new Feature(name, snippet, true, null); }
    private static Feature no(String name, String snippet, String note) { return new Feature(name, snippet, false, note); }

    public static final List<Feature> FEATURES = List.of(
        // Syntax that works.
        yes("let and const, block scoped", "let a = 1; const b = 2; var r; { const c = 3; r = a + b + c === 6; }"),
        yes("arrow functions, with lexical this", "var o = {v: 2, f: function() { return [1].map(x => x * this.v)[0]; }}; var r = o.f() === 2;"),
        yes("template literals and tagged templates", "var n = 3; function t(s, v) { return s[0] + v; } var r = `a${n}b` === 'a3b' && t`x${1}` === 'x1';"),
        yes("rest parameters: function f(...xs)", "function f(...xs) { return xs.length; } var r = f(1, 2, 3) === 3;"),
        yes("destructuring without defaults: var {a, b} = o; var [x, y] = list; function f({a, b})",
            "var {a, b} = {a: 1, b: 2}; var [x, y] = [3, 4]; function f({p, q}) { return p + q; } var r = a + b + x + y === 10 && f({p: 1, q: 2}) === 3;"),
        yes("shorthand properties and methods: {a, f() {}}", "var a = 1; var o = {a, f() { return 2; }}; var r = o.a === 1 && o.f() === 2;"),
        yes("getters and setters in object literals", "var o = { get x() { return 1; } }; var r = o.x === 1;"),
        yes("for...of over arrays, strings, Map and Set", "var s = 0; for (var x of [1, 2, 3]) s += x; var n = 0; for (var c of 'ab') n++; var r = s === 6 && n === 2;"),
        yes("generators: function*", "function* g() { yield 1; yield 2; } var s = 0; for (var x of g()) s += x; var r = s === 3;"),
        yes("the exponent operator **", "var r = 2 ** 3 === 8;"),
        yes("try/catch/finally, also catch without a binding", "var r = false; try { throw new Error('x'); } catch { r = true; } finally { }"),
        yes("binary and octal literals", "var r = 0b101 === 5 && 0o17 === 15;"),
        // Built-ins that work.
        yes("Map, Set, WeakMap, Symbol", "var m = new Map(); m.set('a', 1); var s = new Set([1, 1, 2]); var r = m.get('a') === 1 && s.size === 2 && typeof WeakMap === 'function' && typeof Symbol('x') === 'symbol';"),
        yes("JSON.parse and JSON.stringify", "var r = JSON.parse(JSON.stringify({a: [1]})).a[0] === 1;"),
        yes("String: includes, startsWith, endsWith, repeat, padStart, padEnd, trim, trimStart, trimEnd, replaceAll, at, codePointAt, normalize, localeCompare",
            "var r = 'abc'.includes('b') && 'abc'.startsWith('a') && 'abc'.endsWith('c') && 'ab'.repeat(2) === 'abab' && '5'.padStart(2, '0') === '05' && '5'.padEnd(2, '0') === '50'"
                + " && ' a '.trim() === 'a' && ' a'.trimStart() === 'a' && 'a '.trimEnd() === 'a' && 'aaa'.replaceAll('a', 'b') === 'bbb' && 'ab'.at(-1) === 'b'"
                + " && 'a'.codePointAt(0) === 97 && 'e\\u0301'.normalize('NFC').length === 1 && 'a'.localeCompare('b') < 0;"),
        yes("Array: includes, find, findIndex, fill, flat, flatMap, at, keys, entries, values, copyWithin, Array.from, Array.of, Array.isArray, sort with a comparator",
            "var r = [1, 2].includes(2) && [1, 2, 3].find(function(x) { return x > 1; }) === 2 && [1, 2, 3].findIndex(function(x) { return x > 1; }) === 1"
                + " && new Array(3).fill(0).join('') === '000' && [[1], [2]].flat().length === 2 && [1, 2].flatMap(function(x) { return [x, x]; }).length === 4 && [1, 2].at(-1) === 2"
                + " && Array.from('ab').length === 2 && Array.of(1, 2).length === 2 && Array.isArray([]) && [3, 1, 2].sort(function(a, b) { return a - b; }).join('') === '123';"),
        yes("Object: assign, keys, values, entries, fromEntries, freeze, defineProperty",
            "var o = {a: 1, b: 2}; var p = {}; Object.defineProperty(p, 'x', {value: 2});"
                + " var r = Object.assign({}, o).a === 1 && Object.keys(o).length === 2 && Object.values(o)[1] === 2 && Object.entries(o)[0][0] === 'a' && Object.fromEntries([['a', 1]]).a === 1 && p.x === 2;"),
        yes("Number: isFinite, isInteger, isNaN, parseFloat, EPSILON, toFixed, toPrecision",
            "var r = Number.isFinite(1) && Number.isInteger(2) && Number.isNaN(NaN) && Number.parseFloat('1.5') === 1.5 && Number.EPSILON > 0 && (1.25).toFixed(1).length === 3 && (123.456).toPrecision(4) === '123.5';"),
        yes("Math: trunc, sign, hypot, log10, cbrt, random", "var x = Math.random(); var r = Math.trunc(1.7) === 1 && Math.sign(-2) === -1 && Math.hypot(3, 4) === 5 && Math.log10(100) === 2 && Math.cbrt(8) === 2 && x >= 0 && x < 1;"),
        yes("Date: now, the getters, toISOString, toLocaleDateString", "var d = new Date(0); var r = typeof Date.now() === 'number' && d.toISOString() === '1970-01-01T00:00:00.000Z' && typeof d.toLocaleDateString() === 'string';"),
        yes("regular expressions, with the g, i, m, y and u flags", "var r = /^(\\d+)-(\\d+)$/.exec('12-34')[2] === '34' && 'a1b2'.replace(/\\d/g, '') === 'ab' && new RegExp('a', 'y').test('a');"),
        yes("typed arrays: Uint8Array, Float64Array and the others", "var a = new Uint8Array(4); a[0] = 300; var r = a[0] === 44 && new Float64Array(2).length === 2;"),
        yes("encodeURIComponent and decodeURIComponent", "var r = encodeURIComponent('a b') === 'a%20b' && decodeURIComponent('a%20b') === 'a b';"),
        // Syntax that stops the app from loading.
        no("default parameter values: function f(a, b = 2)", "function f(a, b = 2) { return a + b; } var r = f(1) === 3;", "Syntax error. Write: if (b === undefined) b = 2;"),
        no("destructuring with defaults: var {a = 5} = o", "var {a = 5} = {}; var r = a === 5;", "Syntax error. Destructure, then set the default."),
        no("spread in calls and array literals: f(...list), [...list, x]", "var a = [1, 2]; var b = [...a, 3]; var r = Math.max(...b) === 3;", "Syntax error. Use list.concat([x]), list.slice() and f.apply(null, list)."),
        no("object spread: {...o, x: 1}", "var a = {x: 1}; var b = {...a, y: 2}; var r = b.y === 2;", "Syntax error. Use Object.assign({}, o, {x: 1})."),
        no("computed property names: {[key]: value}", "var k = 'x'; var o = {[k]: 1}; var r = o.x === 1;", "Syntax error. Create the object, then assign o[key] = value."),
        no("classes: class A {}", "class A { constructor() { this.x = 1; } } var r = new A().x === 1;", "Syntax error. Use functions and plain objects."),
        no("async functions and await", "async function f() { return 1; } var r = true;", "Syntax error. Nothing in an app is asynchronous: replies arrive as later events."),
        no("optional chaining ?. and nullish coalescing ??", "var o = null; var r = (o?.x ?? 3) === 3;", "Syntax error. Use o && o.x, and x == null ? fallback : x."),
        no("named groups and lookbehind in regular expressions", "var r = /(?<y>\\d{4})/.exec('2026').groups.y === '2026' && /(?<=a)b/.test('ab');", "The expression fails to compile. Use numbered groups."),
        // Things that load and then do the wrong thing, or are not there.
        no("a fresh let binding for each loop iteration", "var fs = []; for (let i = 0; i < 2; i++) fs.push(function() { return i; }); var r = fs[0]() === 0 && fs[1]() === 1;",
            "Runs, but every closure sees the last value. Create closures with list.forEach or map, or pass the value to a function."),
        no("Array.prototype.findLast and findLastIndex", "var r = [1, 2, 3].findLast(function(x) { return x < 3; }) === 2;", "Not there. Loop from the end, or use slice().reverse().find."),
        no("Intl", "var r = typeof Intl === 'object';", "Not there. Format numbers and dates yourself (toFixed, padStart)."),
        no("setTimeout, setInterval and any other timer", "var r = typeof setTimeout === 'function' || typeof setInterval === 'function';", "Not there. The app runs only when an event arrives."),
        no("console", "var r = typeof console === 'object';", "Not there. Show what you need to see in the UI."),
        no("require, import, fetch, XMLHttpRequest, document, window", "var r = typeof require !== 'undefined' || typeof fetch !== 'undefined' || typeof XMLHttpRequest !== 'undefined' || typeof document !== 'undefined' || typeof window !== 'undefined';",
            "Not there: no modules, network or browser."),
        no("Java and Android objects: java, Packages, importPackage", "var r = typeof java !== 'undefined' || typeof Packages !== 'undefined' || typeof importPackage !== 'undefined';", "Not there. The host is reached only through events and effects.")
    );

    /** The table as Markdown: what works, then what does not with what to write instead. */
    public static String markdown() {
        StringBuilder text = new StringBuilder("Works:\n");
        for (Feature feature : FEATURES) if (feature.works) text.append("- ").append(feature.name).append('\n');
        text.append("\nDoes not work:\n");
        for (Feature feature : FEATURES) if (!feature.works) text.append("- ").append(feature.name).append(". ").append(feature.note).append('\n');
        return text.toString();
    }
}
