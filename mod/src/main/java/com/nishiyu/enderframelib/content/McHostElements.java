package com.nishiyu.enderframelib.content;

import io.github.bulixengine.core.EngineContext;
import io.github.bulixengine.core.dom.element.CustomElementPainter;
import io.github.bulixengine.core.dom.element.ReplacedKind;
import io.github.bulixengine.extension.Extension;
import io.github.bulixengine.extension.ExtensionContext;
import io.github.bulixengine.extension.ImageReference;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Minecraft ホストが持ち込む独自タグ（{@code mc-fluid} / {@code mc-entity} の画像の置換要素、{@code mc-slot} などの展開）と既定の
 * スタイルを、公開の拡張の口（{@code extension}）で登録する拡張（計画書 PUBLIC_API_DESIGN の M6f-5A）。エンジン本体（core）はこれらの
 * タグ名を知らない。クラスパスにあるだけでは効かず、MOD の起動（{@link #installGlobal}）が明示して入れる。
 *
 * <p>拡張の口にまだ無いもの（{@code mc-scene} の場面の採寸〈M6f-5C の採寸と描画〉と、{@code mc-if}・{@code mc-for}・
 * {@code mc-markdown}・独自の空要素の文書の構文〈M6f-5B の解析前の変換〉）は {@link #installGlobal} が内部の文脈へ直に置く。MOD の画面は
 * まだ View でないので、拡張は MOD の画面が使う global の文脈へ入れる（M6f-7 で View の拡張にする）。</p>
 */
public final class McHostElements implements Extension {

    /** 閉じタグを持たない独自タグ（MOD の文書の構文）。 */
    static final Set<String> VOID_ELEMENTS = Set.of("mc-fluid", "mc-entity", "mc-scene", "mc-slot", "mc-slot-grid", "mc-inventory", "mc-bar");

    /** {@code <mc-fluid fluid="...">} → {@code fluid:...} のように参照先へ接頭辞を付ける。 */
    static ImageReference prefixed(String prefix, String attr, String emptyDefault) {
        return (attrs, src) -> {
            if (src.startsWith(prefix)) return src;
            return prefix + attrs.getOrDefault(attr, src.isEmpty() ? emptyDefault : src);
        };
    }

    @Override
    public void install(ExtensionContext ctx) {
        ctx.styles().addUserSheet(STYLE_SHEET);
        // 流体は属性が無いときだけ src を使う（空なら空のまま）
        ctx.elements().define("mc-fluid").image(prefixed("fluid:", "fluid", "")).register();
        ctx.elements().define("mc-entity").image(prefixed("entity:", "entity", "@self")).register();
        for (Map.Entry<String, io.github.bulixengine.extension.ElementTemplate> e : McTagTemplates.all().entrySet()) {
            ctx.elements().define(e.getKey()).expand(e.getValue()).register();
        }
    }

    private static final CustomElementPainter SCENE = () -> ReplacedKind.SCENE;

    /**
     * MOD の文脈（global）へ入れる（MOD の起動と、文書を読む MOD の試験が呼ぶ。2 度目からは何もしない）。拡張の登録に、拡張の口にまだ無い
     * {@code mc-scene}・構文・空要素を足す。
     */
    public static synchronized void installGlobal() {
        EngineContext global = EngineContext.global();
        if (global.host().vocabulary().elements().containsKey("mc-fluid")) return;
        global.updateHost(h -> {
            var installed = io.github.bulixengine.common.ExtensionInstaller.install(List.of(new McHostElements()), h.vocabulary());
            var next = h.withVocabulary(installed.vocabulary())
                    .withReplacedElement("mc-scene", SCENE)
                    .withAttributeAlias("mc-if", "data-if")
                    .withAttributeAlias("mc-for", "data-for")
                    .withMarkdownTag("mc-markdown");
            for (String t : VOID_ELEMENTS) next = next.withVoidElement(t);
            return next;
        });
    }

    /** {@code mc-*} の要素の既定のスタイルとチャットの色の変数（利用者の層。以前は :core の ua.css にあった。計画書 M6a-3）。 */
    static final String STYLE_SHEET = readStyleSheet();

    private static String readStyleSheet() {
        try (java.io.InputStream is = McHostElements.class.getResourceAsStream("/assets/enderframelib/css/minecraft.css")) {
            if (is == null) throw new IllegalStateException("minecraft.css が MOD の資源に無い");
            return new String(is.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
