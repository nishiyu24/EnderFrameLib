package com.nishiyu.enderframelib.content;

import io.github.bulixengine.core.EngineContext;
import io.github.bulixengine.extension.Extension;
import io.github.bulixengine.extension.ExtensionContext;
import io.github.bulixengine.extension.ImageReference;
import io.github.bulixengine.extension.IntrinsicSize;
import java.util.List;
import java.util.Map;

/**
 * Minecraft ホストが持ち込む独自タグ（{@code mc-fluid} / {@code mc-entity} の画像の置換要素、{@code mc-slot} などの展開）と既定の
 * スタイルを、公開の拡張の口（{@code extension}）で登録する拡張（計画書 PUBLIC_API_DESIGN の M6f-5A）。エンジン本体（core）はこれらの
 * タグ名を知らない。クラスパスにあるだけでは効かず、MOD の起動（{@link #installGlobal}）が明示して入れる。
 *
 * <p>{@code mc-scene} は固有の大きさだけを持つ置換要素（{@code intrinsicSize}。M6f-5C）で、中身は MOD の GPU のテクスチャが描く。MOD の
 * 画面はまだ View でないので、拡張は MOD の画面が使う global の文脈へ入れる（M6f-7 で View の拡張にする）。文書の独自の構文
 * （{@code mc-if} などの属性の別名・{@code mc-markdown}・独自の空要素）は M6f-5B で無くした: MOD の文書は独自の要素を開始と終了のタグの
 * 組で書く（{@code <mc-bar …></mc-bar>}）。</p>
 */
public final class McHostElements implements Extension {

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
        // ブロックの場面: 幅は包含ブロックいっぱい（最小 64）、高さ 120。中身は MOD の GPU のテクスチャ（MinecraftHostTextures）が描く（M6f-5C）
        ctx.elements().define("mc-scene").intrinsicSize(attributes -> SCENE_SIZE).register();
        for (Map.Entry<String, io.github.bulixengine.extension.ElementTemplate> e : McTagTemplates.all().entrySet()) {
            ctx.elements().define(e.getKey()).expand(e.getValue()).register();
        }
    }

    private static final IntrinsicSize SCENE_SIZE = IntrinsicSize.fillingWidth(64, 120);

    /**
     * MOD の文脈（global）へ入れる（MOD の起動と、文書を読む MOD の試験が呼ぶ。2 度目からは何もしない）。
     */
    public static synchronized void installGlobal() {
        EngineContext global = EngineContext.global();
        if (global.host().vocabulary().elements().containsKey("mc-fluid")) return;
        global.updateHost(h -> {
            var installed = io.github.bulixengine.common.ExtensionInstaller.install(List.of(new McHostElements()), h.vocabulary());
            return h.withVocabulary(installed.vocabulary());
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
