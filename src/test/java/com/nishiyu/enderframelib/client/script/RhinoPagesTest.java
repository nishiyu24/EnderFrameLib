package com.nishiyu.enderframelib.client.script;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.KeptValues;
import io.github.bulixengine.web.EventInit;
import io.github.bulixengine.web.HTMLInputElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Rhino で動かすページの {@code <script>}（EF12-3）: 何ができ、何に触れず、書き間違いがどう止まるか。 */
class RhinoPagesTest {

    /** 式と、その値。 */
    private static void values(String... table) {
        List<String> bad = new ArrayList<>();
        for (int i = 0; i < table.length; i += 2) {
            String got = ScriptedPage.value(table[i]);
            if (!got.equals(table[i + 1])) bad.add(table[i] + " → " + got + "（" + table[i + 1] + " のはず）");
        }
        assertTrue(bad.isEmpty(), String.join("\n", bad));
    }

    // ------------------------------------------------------------------ 書けること

    @Test
    @DisplayName("ボタンを押すと数える: 受け手・文字・クラス・スタイルが、Web の書き方のまま動く")
    void aCounter() {
        try (ScriptedPage page = new ScriptedPage("""
                <button id=b>+</button><p id=n>0</p>
                <script>
                  let n = 0;
                  const b = document.getElementById('b');
                  b.addEventListener('click', e => {
                    n++;
                    document.getElementById('n').textContent = n;
                    b.style.backgroundColor = n > 1 ? 'red' : 'green';
                    b.classList.add('hit');
                    console.log(e.type, e.target === b, b.style.backgroundColor, b.className, { n: n });
                  });
                </script>""")) {
            page.click("b");
            page.click("b");
            assertEquals("2", page.text("n"));
            assertEquals(List.of("click true green hit {\"n\":1}", "click true red hit {\"n\":2}"), page.log);
            assertEquals(List.of(), page.failures);
        }
    }

    @Test
    @DisplayName("同じ関数は 1 度だけ付き、外せる。this は、受けた要素")
    void listenersComeOff() {
        try (ScriptedPage page = new ScriptedPage("""
                <button id=b>+</button>
                <script>
                  const b = document.getElementById('b');
                  function f(e) { console.log('f ' + (this === b)); b.removeEventListener('click', f); }
                  b.addEventListener('click', f); b.addEventListener('click', f);
                  b.addEventListener('click', { handleEvent(e) { console.log('object ' + (this.name === 'o')); }, name: 'o' });
                  b.addEventListener('click', () => console.log('once'), { once: true });
                  b.addEventListener('click', e => { console.log('capture ' + e.eventPhase); }, true);
                </script>""")) {
            page.click("b");
            page.click("b");
            assertEquals(List.of(), page.failures);
            assertEquals(1, page.log.stream().filter(l -> l.equals("f true")).count(), page.log.toString());
            assertEquals(2, page.log.stream().filter(l -> l.equals("object true")).count(), page.log.toString());
            assertEquals(1, page.log.stream().filter(l -> l.equals("once")).count(), page.log.toString());
        }
    }

    @Test
    @DisplayName("一覧を組む: 要素を作り、並べ替え、NodeList を番号・for…of・forEach で読む")
    void aList() {
        try (ScriptedPage page = new ScriptedPage("""
                <ul id=l></ul>
                <script>
                  const items = [{name: 'iron', n: 3}, {name: 'coal', n: 9}];
                  items.sort((a, b) => b.n - a.n);
                  for (let it of items) { let li = document.createElement('li'); li.textContent = `${it.name} x${it.n}`; li.dataset.n = it.n; document.getElementById('l').appendChild(li); }
                  const all = document.querySelectorAll('li');
                  console.log(all.length, all[0].textContent, all[1].dataset.n, all[2]);
                  for (let li of all) console.log('of', li.textContent);
                  all.forEach((li, i) => console.log('each', i, li.textContent));
                  document.getElementById('l').classList.add('x', 'y');
                  console.log(document.getElementById('l').classList[1], document.getElementById('l').children[0].tagName);
                </script>""")) {
            assertEquals(List.of(), page.failures);
            assertEquals("coal x9iron x3", page.text("l"));
            assertEquals(List.of("2 coal x9 3 undefined", "of coal x9", "of iron x3", "each 0 coal x9", "each 1 iron x3", "y LI"), page.log);
        }
    }

    @Test
    @DisplayName("タイマーと rAF: 時間が来たら動き、消せて、引数も渡せる")
    void timers() {
        try (ScriptedPage page = new ScriptedPage("""
                <script>
                  let t = 0;
                  const id = setInterval(() => { t++; if (t == 3) { clearInterval(id); console.log('three'); } }, 100);
                  setTimeout(function (a, b) { console.log('once', a, b); }, 50, 'x', 'y');
                  setTimeout(() => console.log('soon'));
                  clearTimeout(setTimeout(() => console.log('never'), 10));
                  requestAnimationFrame(at => console.log('frame', typeof at));
                </script>""")) {
            page.frames(60);
            assertEquals(List.of(), page.failures);
            assertEquals(List.of("frame number", "once x y", "soon", "three"), page.log.stream().sorted().toList());
        }
    }

    @Test
    @DisplayName("イベントと観察: new で作り、{…} の設定を渡せる")
    void constructors() {
        try (ScriptedPage page = new ScriptedPage("""
                <div id=a><p id=p>x</p></div>
                <script>
                  const p = document.getElementById('p'), a = document.getElementById('a');
                  a.addEventListener('ping', e => { console.log('ping', e.detail, e.bubbles, e.cancelable); e.preventDefault(); });
                  console.log(p.dispatchEvent(new CustomEvent('ping', { detail: 7, bubbles: true, cancelable: true, unknown: 1 })));
                  p.addEventListener('data', e => console.log(e.detail.name, e.detail.list.length));
                  p.dispatchEvent(new CustomEvent('data', { detail: { name: 'iron', list: [1, 2] } }));
                  p.dispatchEvent(new Event('ping'));
                  new MutationObserver(list => list.forEach(r => console.log(r.type, r.attributeName, r.oldValue)))
                      .observe(p, { attributes: true, attributeOldValue: true, attributeFilter: ['title'] });
                  p.title = 'one'; p.id = 'q'; p.title = 'two';
                  const stop = new AbortController();
                  p.addEventListener('click', () => console.log('aborted'), { signal: stop.signal });
                  stop.abort();
                  p.click();
                </script>""")) {
            page.frames(2);
            assertEquals(List.of(), page.failures);
            assertEquals(List.of("ping 7 true true", "false", "iron 2", "attributes title null", "attributes title one"), page.log);
        }
    }

    @Test
    @DisplayName("大域の名前は Window のもの。スクリプトの変数は、次の <script> からも見える")
    void globals() {
        try (ScriptedPage page = new ScriptedPage("<script>var a = 1; let b = 2; window.c = 3;</script><script>console.log(a, b, c, window.a, self === window, globalThis === window, innerWidth, window.innerWidth, window.document === document)</script>")) {
            assertEquals(List.of(), page.failures);
            assertEquals(List.of("1 2 3 1 true true 300 300 true"), page.log.stream().map(l -> l.replace(".0", "")).toList());
        }
    }

    @Test
    @DisplayName("要素に付けた値は、同じ要素を引き直しても残る")
    void valuesOnElements() {
        values("(document.getElementById('x').count = 5, document.getElementById('x').count + 1)", "6",
                "document.getElementById('x').nope", "undefined",
                "'nope' in document.getElementById('x')", "false",
                "document.querySelector('p') === document.getElementById('x')", "true");
    }

    @Test
    @DisplayName("要素の値を書き換える: 型が 2 つある値も、style と class への代入も、Web のとおり")
    void settingValues() {
        values("(document.body.hidden = true, document.body.hidden)", "true",
                "(document.body.title = 5, document.body.title)", "5",
                "(document.body.style = 'color: red', document.body.style.color)", "red",
                "(document.body.classList = 'q', document.body.className)", "q",
                "(document.getElementById('x').append('a', document.createElement('b'), 1), document.getElementById('x').innerHTML)", "texta<b></b>1");
        try (ScriptedPage page = new ScriptedPage("""
                <canvas id=c width=20 height=20></canvas><p id=p></p>
                <script>const g = document.getElementById('c').getContext('2d'); g.fillStyle = '#ff0000'; g.fillRect(0, 0, 10, 10); g.lineWidth = 3; console.log(g.fillStyle, g.lineWidth, g.getImageData === undefined);</script>
                <script>document.getElementById('p').parentNode = null;</script>
                <script>document.getElementById('p').addEventListener('click');</script>
                <script>document.querySelector('p[');</script>""")) {
            assertEquals("#ff0000 3", page.log.getFirst().substring(0, 9));
            assertTrue(page.failures.get(0).contains("'parentNode' can only be read"), page.failures.toString());
            assertTrue(page.failures.stream().noneMatch(f -> f.contains("bulixengine") || f.contains("Java")), page.failures.toString());
        }
    }

    @Test
    @DisplayName("JSON: 書いたものを読み戻すと、同じ値になる（KubeJS の Rhino のものは、改行と \\ を逃がさない）")
    void json() {
        values("JSON.stringify({a: [1, 2.5, -0, 1e21, NaN], b: 'x', c: null, d: undefined, e: () => 1, f: [undefined], g: true})", "{\"a\":[1,2.5,0,1e+21,null],\"b\":\"x\",\"c\":null,\"f\":[null],\"g\":true}",
                "(function () { const s = 'a\\n\\t\\\\ \"q\" \\u0001 日本'; return JSON.parse(JSON.stringify({s: s})).s === s })()", "true",
                "JSON.stringify('x')", "\"x\"",
                "JSON.stringify(undefined)", "undefined",
                "JSON.stringify([new Date(0)])", "[\"1970-01-01T00:00:00.000Z\"]",
                "JSON.stringify({a: {b: 1}}, null, 2)", "{\n  \"a\": {\n    \"b\": 1\n  }\n}",
                "JSON.stringify({a: 1, b: 2, c: {a: 3}}, ['a', 'c'])", "{\"a\":1,\"c\":{\"a\":3}}",
                "JSON.stringify({a: 1, b: 'x'}, (k, v) => typeof v == 'number' ? v + 1 : v)", "{\"a\":2,\"b\":\"x\"}",
                "(function () { let a = {}; a.a = a; return JSON.stringify(a) })()", "! TypeError: an object that contains itself cannot be written as JSON");
    }

    // ------------------------------------------------------------------ 触れないこと

    @Test
    @DisplayName("Java の型・ファイル・ネットワークに触れない")
    void nothingOutsideThePage() {
        for (String name : List.of("java", "javax", "Packages", "importPackage", "importClass", "Java", "JavaAdapter", "JavaImporter", "getClass", "require", "load", "print", "fetch", "XMLHttpRequest", "WebSocket", "process")) {
            assertEquals("undefined", ScriptedPage.value("typeof " + name), name);
        }
        for (String on : List.of("document", "window", "document.body", "document.getElementById('x')", "document.getElementById('x').classList", "document.title", "localStorage", "console",
                "document.querySelectorAll('p')", "document.addEventListener", "new Event('x')", "document.getElementById('x').dataset", "setTimeout")) {
            for (String member : List.of("getClass", "class", "hashCode", "wait", "notify", "clone", "getBytes", "root", "node")) {
                assertEquals("undefined", ScriptedPage.value("typeof " + on + "." + member), on + "." + member);
            }
        }
        values("document.getElementById('x').style.getClass === ''", "true", // 知らない CSS の名前と同じ
                "document", "[object Document]",
                "document.getElementById('x')", "[object HTMLElement]",
                "(function () { return this.constructor.constructor('return typeof java')() })()", "undefined",
                "eval('typeof Packages')", "undefined");
    }

    // ------------------------------------------------------------------ 書き間違い

    @Test
    @DisplayName("失敗は、ファイルの名前と行で知らせ、次のスクリプトと受け手は動く")
    void mistakesAreReported() {
        try (ScriptedPage page = new ScriptedPage("""
                <button id=b>+</button>
                <script>
                  const x = ;
                </script>
                <script>
                  const b = document.getElementById('b');
                  b.addEventListener('click', () => {
                    nothing();
                  });
                  b.addEventListener('click', () => console.log('still'));
                  b.onclick = () => {};
                </script>""")) {
            page.click("b");
            assertEquals(3, page.failures.size(), page.failures.toString());
            assertTrue(page.failures.get(0).startsWith("page.html:2: "), page.failures.get(0));
            assertTrue(page.failures.get(1).startsWith("page.html:7: ") && page.failures.get(1).contains("addEventListener('click'"), page.failures.get(1));
            assertTrue(page.failures.get(2).startsWith("page.html:4: ") && page.failures.get(2).contains("nothing"), page.failures.get(2));
            assertEquals(List.of("still"), page.log);
        }
    }

    @Test
    @DisplayName("止まらないスクリプトは、受けも片付けもさせずに止まり、ページは続く")
    void endlessScriptsStop() {
        for (String endless : List.of("while (true) {}", "try { while (true) {} } catch (e) { mark('caught'); } finally { mark('finally'); }", "(function f() { return f(); })()", "(function f() { f(); f(); })()",
                "(function () { let l = []; for (;;) l.push([1, 2, 3]); })()", "(function () { let s = 'x'; for (;;) s += 'x'; })()", "for (;;) document.getElementById('p').title = 'x'")) {
            try (ScriptedPage page = new ScriptedPage("<p id=p>before</p><script>function mark(t) { document.getElementById('p').textContent = t; }\n" + endless + "</script>"
                    + "<script>document.getElementById('p').textContent += ' after'; document.getElementById('p').addEventListener('click', () => console.log('click'));</script>")) {
                page.click("p");
                assertEquals(1, page.failures.size(), endless + ": " + page.failures);
                assertEquals("before after", page.text("p"), endless);
                assertEquals(List.of("click"), page.log, endless);
            }
        }
    }

    @Test
    @DisplayName("止めた所の、ファイルと行を知らせる")
    void whereItWasStopped() {
        try (ScriptedPage page = new ScriptedPage("<p id=p></p><script>\ndocument.getElementById('p').addEventListener('click', () => {\n  let n = 0;\n  for (;;) {\n    n++;\n  }\n});</script>")) {
            page.click("p");
            assertEquals(1, page.failures.size());
            assertTrue(page.failures.getFirst().matches("page\\.html:[456]: it ran for longer than 200 ms and was stopped"), page.failures.getFirst());
        }
    }

    @Test
    @DisplayName("止まらない受け手が続けば、そのページのスクリプトを全て止める")
    void aPageThatKeepsHangingIsStopped() {
        try (ScriptedPage page = new ScriptedPage("<p id=p></p><script>document.getElementById('p').addEventListener('click', () => { console.log('in'); while (true) {} });</script>")) {
            for (int i = 0; i < 5; i++) page.click("p");
            assertEquals(3, page.log.size());
            assertTrue(page.failures.getLast().contains("no more scripts"), page.failures.toString());
        }
    }

    @Test
    @DisplayName("動かしてはいけないページになったら、受け手もタイマーも動かず、くり返すタイマーは消える")
    void stopsWhenNoLongerAllowed() {
        try (ScriptedPage page = new ScriptedPage("<p id=p></p><script>document.getElementById('p').addEventListener('click', () => console.log('click')); setInterval(() => console.log('tick'), 20);</script>")) {
            page.frames(4);
            page.click("p");
            assertTrue(page.log.contains("tick") && page.log.contains("click"));
            page.allowed = false;
            page.log.clear();
            page.frames(4);
            page.click("p");
            page.allowed = true;
            page.frames(10);
            assertEquals(List.of(), page.log);
        }
    }

    @Test
    @DisplayName("毎フレーム作る関数と、消した要素の受け手は、溜まらない")
    void finishedFunctionsAreForgotten() {
        try (ScriptedPage page = new ScriptedPage("""
                <ul id=l></ul>
                <script>
                  function draw() {
                    const l = document.getElementById('l');
                    l.innerHTML = '';
                    const li = document.createElement('li');
                    li.addEventListener('click', () => console.log('click'));
                    l.appendChild(li);
                    requestAnimationFrame(() => draw());
                  }
                  draw();
                </script>""")) {
            page.frames(500);
            assertEquals(List.of(), page.failures);
            for (int i = 0; i < 50 && page.callbacks() > 50; i++) System.gc();
            assertTrue(page.callbacks() <= 50, "残った受け手 " + page.callbacks());
            page.read(d -> d.querySelector("li").dispatchEvent(d.getDefaultView().newEvent("click", new EventInit())));
            assertEquals(List.of("click"), page.log, "使っている受け手は残る");
        }
    }

    // ------------------------------------------------------------------ localStorage

    @Test
    @DisplayName("localStorage: 関数でも、名前を直に書いても読み書きでき、いっぱいなら例外になる")
    void localStorage() {
        try (ScriptedPage page = new ScriptedPage("<script>localStorage.setItem('n', 5); localStorage.theme = 'dark'; console.log(localStorage.getItem('n') + 1, localStorage.theme, localStorage.length, localStorage.getItem('none'), localStorage.none, "
                + "localStorage.key(0), localStorage.key(9), Object.keys(localStorage).join()); delete localStorage.theme; localStorage.removeItem('n'); console.log(localStorage.length);\n"
                + "try { localStorage.setItem('big', 'x'.repeat(" + KeptValues.LIMIT + ")); } catch (e) { console.log(String(e).includes('QuotaExceededError')); } localStorage.setItem('a', ''); localStorage.clear(); console.log(localStorage.length)</script>")) {
            assertEquals(List.of(), page.failures);
            assertEquals(List.of("51 dark 2 null undefined n null n,theme", "0", "true", "0"), page.log);
        }
    }

    // ------------------------------------------------------------------ Rhino に無いもの（docs の一覧と同じ）

    @Test
    @DisplayName("Rhino に無い書き方は、動かずに知らせる。文書の一覧と同じ")
    void whatRhinoLacks() {
        for (String missing : List.of("class A {}", "((a, b = 1) => b)(1)", "((...r) => r.length)(1)", "[...[1]]", "({...{a: 1}})", "({a}) => a", "let {a, b = 1} = {}", "async function f() {}", "/(?<y>a)/.exec('a')", "try {} catch {}", "let a; a ??= 1",
                "[[1]].flat()", "[1].at(0)", "Object.fromEntries([])", "'a'.replaceAll('a', 'b')")) {
            assertTrue(ScriptedPage.value("eval(" + quoted(missing) + ")").matches("(?s)(! |failed ).*"), missing);
        }
        // 値を取り違える所。直った版の Rhino になったら、文書の注意も消す
        values("(function () { let r = ''; for (const i of [1, 2]) { const k = i; r += k } return r })()", "11",
                "(function () { let r = ''; for (const i of [1, 2]) { let k = i; r += k } return r })()", "12",
                "(function () { const f = []; for (let i = 0; i < 2; i++) f.push(() => i); return f[0]() })()", "2",
                "(function () { const f = []; [0, 1].forEach(i => f.push(() => i)); return f[0]() })()", "0",
                "null ?? 5", "0", "(function () { const five = 5; return null ?? five })()", "5");
        values("typeof Promise", "undefined",
                "2 ** 3", "8", "'x'.padStart(3, '-')", "--x", "[1, 2].includes(2)", "true", "({a: {b: 2}})?.a?.b", "2", "Object.entries({a: 1}).length", "1", "typeof Map", "function");
    }

    @Test
    @DisplayName("手引き（docs/page-scripts.html）のサンプルは、そのまま動く。実機のスクリプトが開くページも、同じもの")
    void theGuide() throws IOException {
        String guide = Files.readString(Path.of("docs/page-scripts.html"));
        String page = code(guide, "html"), script = code(guide, "js"), folder = "src/devTest/kubejs/assets/kubetest/enderframe_ui/notes.";
        assertEquals(page, Files.readString(Path.of(folder + "html")));
        assertEquals(script, Files.readString(Path.of(folder + "js")));
        try (ScriptedPage notes = new ScriptedPage(page.replace("<script src=\"notes.js\"></script>", "<script>" + script + "</script>"))) {
            for (String note : List.of("iron", "gold")) {
                notes.read(d -> { ((HTMLInputElement) d.getElementById("text")).setValue(note); return null; });
                notes.click("add");
            }
            assertEquals("irongold", notes.text("list"));
            assertEquals("[\"iron\",\"gold\"]", notes.storage().get("notes"));
            notes.read(d -> { d.querySelector("li").setAttribute("id", "first"); return null; });
            notes.click("first");
            assertEquals("gold", notes.text("list"));
            assertEquals(List.of(), notes.failures);
        }
    }

    private static String code(String guide, String language) {
        String start = "<code class=\"language-" + language + "\">";
        int from = guide.indexOf(start) + start.length();
        return guide.substring(from, guide.indexOf("</code>", from)).replace("&quot;", "\"").replace("&#x27;", "'").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&");
    }

    private static String quoted(String code) { return "'" + code.replace("'", "\\'") + "'"; }

    @Test
    @DisplayName("console: 種類・呼んだ行・要素の名前。自分を含むものでも投げない（EF13-9）")
    void consoleSaysWhatItWasGiven() {
        try (ScriptedPage page = new ScriptedPage("""
                <p id=x class='a b'>text</p><p>2</p>
                <script>
                console.log('a', 1, {n: [1]}, document.getElementById('x'));
                console.log(document.querySelectorAll('p'));
                const me = {}; me.me = me;
                console.log(me, undefined, null);
                console.table([{n: 1}, 'x']);
                console.assert(1 === 1, 'no');
                console.assert(false, 'yes');
                console.count(); console.count(); console.count('c');
                </script>""")) {
            assertEquals(List.of(), page.failures);
            assertEquals(List.of("a 1 {\"n\":[1]} p#x.a.b", "(2) [p#x.a.b, p]", "[object Object] undefined null", "0: {\"n\":1}\n1: x", "assertion failed: yes", "default: 1", "default: 2", "c: 1"), page.log);
            assertEquals("page.html:2", page.places.getFirst());
        }
    }

    @Test
    @DisplayName("打ったコード: 答え・$・$$・$0・前に打った変数。ページの名前は隠さない。失敗と時間切れは、ページを止めない（EF13-9）")
    void typedCode() {
        try (ScriptedPage page = new ScriptedPage("<p id=x>text</p><p>2</p><script>var gold = 5; function add() { return ++gold; }</script>")) {
            assertEquals(List.of("6"), page.type("add()", null));
            assertEquals(List.of("\"6!\""), page.type("gold + '!'", null));
            assertEquals(List.of("undefined"), page.type("var mine = $0.textContent", "x"));
            assertEquals(List.of("\"text\""), page.type("mine", null));
            assertEquals(List.of("undefined"), page.type("$0", null));
            assertEquals(List.of("p#x"), page.type("$('p')", null));
            assertEquals(List.of("(2) [p#x, p]"), page.type("$$('p')", null));
            assertEquals(List.of("{\"a\":1}"), page.type("{a: 1}", null));
            assertEquals(List.of("said", "undefined"), page.type("console.log('said')", null));
            assertEquals(1, page.type("nothing.here", null).size());
            assertTrue(page.failures.getFirst().startsWith("console:1: "), page.failures.toString());
            for (int i = 0; i < 4; i++) assertTrue(page.type("while (true) {}", null).getFirst().contains(TooLong.TEXT));
            assertEquals(List.of("7"), page.type("add()", null));
        }
        try (ScriptedPage page = new ScriptedPage("<p>1</p>")) {
            assertEquals(List.of("(1) [p]"), page.type("$$('p')", null), "スクリプトの無いページでも");
        }
        try (ScriptedPage page = new ScriptedPage("<script>var $ = 'mine'</script>")) {
            assertEquals(List.of("\"mine\""), page.type("$", null));
        }
    }
}
