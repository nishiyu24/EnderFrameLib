package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.content.McHostElements;
import com.nishiyu.enderframelib.network.HtmlNodeSerializer;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Node;
import net.minecraft.nbt.CompoundTag;

/** 試験の補助: サーバーと同じく公開の {@code DOMParser} で解析した木を、{@code dom_sync} の形のタグにする（M6f-7E）。 */
public final class ServerTrees {
    private ServerTrees() {}

    /** サーバーのセッションと同じ解析器（MOD の独自要素の展開を含む）で文書を作る。 */
    public static Document parse(String html) {
        return McHostElements.documentParser().parseFromString(html, "text/html");
    }

    /** {@code html} を解析した木と、別に送る CSS {@code css} を運ぶ {@code dom_sync} のタグ。 */
    public static CompoundTag syncPacket(String html, String css, int rootW, int rootH) {
        CompoundTag tag = new CompoundTag();
        tag.put("DomTree", HtmlNodeSerializer.serialize(parse(html)));
        tag.putString("CssString", css);
        tag.putInt("RootW", rootW);
        tag.putInt("RootH", rootH);
        return tag;
    }

    /** 差分の挿入で運ぶ 1 つの部分木（{@code html} の body の最初の子）。 */
    public static CompoundTag subtree(String html) {
        Node first = parse(html).getBody().getFirstChild();
        return HtmlNodeSerializer.serializeSubtree(first);
    }
}
