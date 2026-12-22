package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 部分木の所有者（MOD のサーバー同期の決まり）。同じ DOM をクライアントのコードとサーバーの変異レコードの両方が触れるので、衝突したときに
 * どちらが正かを部分木ごとに決める。
 *
 * <ul>
 *   <li>{@link #SERVER}: サーバーが正。クライアントのコードは書けるが、次のサーバー変異（と再同期）で上書きされる。</li>
 *   <li>{@link #CLIENT}: クライアントが正。サーバー変異は届いても適用されず、再同期でも作り直されない。</li>
 * </ul>
 *
 * <p>要素の {@code data-owner="server|client"} 属性で宣言し、子孫へ継承される。属性が無い部分木はセッションの既定に従う（サーバーと同期する
 * セッションは {@link #SERVER}、テンプレートやクライアントだけで開いた文書は {@link #CLIENT}）。M6f-7D でエンジンの内部（節の欄と文書の
 * 既定）から MOD へ移し、公開の DOM だけで読む。</p>
 */
public enum Ownership {
    SERVER,
    CLIENT;

    /** 所有者を宣言する属性名。 */
    public static final String ATTRIBUTE = "data-owner";

    /** 属性値（大文字小文字は問わない）から所有者を引く。未知の値や null は null。 */
    public static @Nullable Ownership parse(@Nullable String attributeValue) {
        if (attributeValue == null) return null;
        return switch (attributeValue.trim().toLowerCase(Locale.ROOT)) {
            case "server" -> SERVER;
            case "client" -> CLIENT;
            default -> null;
        };
    }

    /** 節 {@code node} が属する部分木の所有者。祖先へ向かって最初の {@code data-owner} 属性が決め、無ければ {@code documentDefault}。 */
    public static Ownership of(@Nullable Node node, Ownership documentDefault) {
        for (Node current = node; current != null; current = current.getParentNode()) {
            if (current instanceof Element el) {
                Ownership declared = parse(el.getAttribute(ATTRIBUTE));
                if (declared != null) return declared;
            }
        }
        return documentDefault;
    }
}
