package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.extension.Extension;
import io.github.bulixengine.extension.ExtensionContext;
import io.github.bulixengine.extension.ImageReference;
import io.github.bulixengine.extension.IntrinsicSize;
import java.util.Map;

/**
 * Minecraft ホストが持ち込む独自タグ（{@code mc-fluid} / {@code mc-entity} の画像の置換要素、{@code mc-slot} などの展開）と既定の
 * スタイルを、公開の拡張の口（{@code extension}）で登録する拡張（計画書 §2.5 の M6f-5A）。エンジン本体（core）はこれらの
 * タグ名を知らない。クラスパスにあるだけでは効かず、MOD のエンジン（{@code ClientViews}）の既定の拡張として明示して入れる。ビューに属さない
 * 文書（サーバーのセッション・クライアントのテンプレート）は {@link #documentParser} の {@code DOMParser} で読み、同じ独自要素を展開する。
 *
 * <p>{@code mc-scene}・{@code mc-entity} は固有の大きさを持つ置換要素（{@code intrinsicSize}。M6f-5C）で、中身はクライアントのレンダラー
 * （{@link ClientContent}。M6f-7F。以前は {@code mc-entity} が {@code entity:} の画像で、どちらも MOD がエンジンの内部の口でフレームごとに
 * 描いた）。サーバーと {@link #documentParser} はレンダラーを持たない（固有の大きさだけ）。global の文脈へ入れる口（{@code installGlobal}）は
 * M6f-7E で消した。文書の独自の構文
 * （{@code mc-if} などの属性の別名・{@code mc-markdown}・独自の空要素）は M6f-5B で無くした: MOD の文書は独自の要素を開始と終了のタグの
 * 組で書く（{@code <mc-bar …></mc-bar>}）。</p>
 */
public final class McHostElements implements Extension {

    /** Minecraft だけが描ける中身（クライアントだけ。レンダラー・書体・画像のスキーム）。 */
    public interface ClientContent {
        /** {@code <mc-scene>} のレンダラー。 */
        io.github.bulixengine.extension.ElementRenderer scene();

        /** {@code <mc-entity>} のレンダラー。 */
        io.github.bulixengine.extension.ElementRenderer entity();

        /** 書体・画像のスキームを入れる。 */
        void install(ExtensionContext ctx);
    }

    /** クライアントの中身（サーバー・解析器は null）。 */
    private final ClientContent client;

    /** レンダラーの無い要素の定義（サーバーのセッションの文書・{@link #documentParser}）。 */
    public McHostElements() {
        this(null);
    }

    /** @param client Minecraft だけが描ける中身（null なら固有の大きさだけ） */
    public McHostElements(ClientContent client) {
        this.client = client;
    }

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
        // エンティティ: 48 x 48。ブロックの場面: 幅は包含ブロックいっぱい（最小 64）、高さ 120。中身はクライアントのレンダラー（M6f-7F）
        var entity = ctx.elements().define("mc-entity").intrinsicSize(attributes -> ENTITY_SIZE);
        var scene = ctx.elements().define("mc-scene").intrinsicSize(attributes -> SCENE_SIZE);
        if (client != null) {
            entity.renderer(client.entity());
            scene.renderer(client.scene());
            client.install(ctx);
        }
        entity.register();
        scene.register();
        for (Map.Entry<String, io.github.bulixengine.extension.ElementTemplate> e : McTagTemplates.all().entrySet()) {
            ctx.elements().define(e.getKey()).expand(e.getValue()).register();
        }
    }

    private static final IntrinsicSize SCENE_SIZE = IntrinsicSize.fillingWidth(64, 120);
    private static final IntrinsicSize ENTITY_SIZE = IntrinsicSize.of(48, 48);

    /**
     * ビューに属さない文書を読む {@code DOMParser}（{@code mc-*} の独自要素を展開する。後の {@code innerHTML} も同じ）。サーバーの
     * セッションの文書とクライアントのテンプレートが使う。解析器は不変なので MOD に 1 つ（作るときだけエンジンを開き、すぐ閉じる）。M6f-7E
     */
    public static io.github.bulixengine.web.DOMParser documentParser() {
        return Parser.INSTANCE;
    }

    private static final class Parser {
        static final io.github.bulixengine.web.DOMParser INSTANCE = create();

        private static io.github.bulixengine.web.DOMParser create() {
            try (var engine = io.github.bulixengine.host.BulixEngine.builder().workerThreads(1).extension(McHostElements::new).build()) {
                return engine.newDOMParser();
            }
        }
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
