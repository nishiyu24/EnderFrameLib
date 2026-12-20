package com.nishiyu.enderframelib.network;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.Text;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * サーバーの文書の木を NBT で運ぶ（M6f-7E で公開の DOM の上に書き直した。以前はエンジンの内部の節の型と番号を運んでいた）。
 *
 * <p>運ぶのは要素（局所名・属性・子。{@code template} は中身を子として）と文字だけで、注釈と文書型は運ばない。宛先は id で指す
 * （{@link DomMutationRecord}）ので節の番号は運ばない。組み立ては受け手の文書の {@code createElement}・{@code createTextNode} で行い、
 * 受け手の文書の外の節を作らない。</p>
 */
@org.jetbrains.annotations.ApiStatus.Internal
public final class HtmlNodeSerializer {

    /** 深すぎる入れ子はスタックの溢れを狙ったものとみなし、それより下を捨てる。 */
    private static final int MAX_DEPTH = 256;

    /** 文書の根を表す {@code tag}。 */
    private static final String ROOT = "#document"; // 要素の名前と重ならない（"#" で始まる名前は要素にしない）

    private HtmlNodeSerializer() {}

    /** 文書 {@code document} の子（{@code <html>}）を直列化する。 */
    public static CompoundTag serialize(@Nullable Document document) {
        CompoundTag tag = new CompoundTag();
        if (document == null) return tag;
        tag.putString("tag", ROOT);
        putChildren(tag, document);
        return tag;
    }

    /** 部分木 1 つを直列化する（差分の挿入。要素か文字でなければ空）。 */
    public static CompoundTag serializeSubtree(Node node) {
        CompoundTag tag = serializeNode(node);
        return tag != null ? tag : new CompoundTag();
    }

    private static @Nullable CompoundTag serializeNode(Node node) {
        if (node instanceof Text text) {
            CompoundTag tag = new CompoundTag();
            tag.putString("tag", "#text");
            tag.putString("text", text.getData());
            return tag;
        }
        if (!(node instanceof Element el)) return null;
        CompoundTag tag = new CompoundTag();
        tag.putString("tag", el.getLocalName());
        if (el.hasAttributes()) {
            ListTag attrs = new ListTag(); // 名前と値を交互に（属性の順を保つ。CompoundTag は順を持たない）
            for (String name : el.getAttributeNames()) {
                attrs.add(StringTag.valueOf(name));
                attrs.add(StringTag.valueOf(el.getAttribute(name)));
            }
            tag.put("attrs", attrs);
        }
        putChildren(tag, el instanceof HTMLTemplateElement t ? t.getContent() : el);
        return tag;
    }

    private static void putChildren(CompoundTag tag, Node parent) {
        ListTag children = new ListTag();
        for (Node c = parent.getFirstChild(); c != null; c = c.getNextSibling()) {
            CompoundTag child = serializeNode(c);
            if (child != null) children.add(child);
        }
        if (!children.isEmpty()) tag.put("children", children);
    }

    /** {@link #serialize} の出力の根の子（{@code <html>} ほか）を、{@code target} の節として組む（まだどこにもつながない）。 */
    public static List<Node> deserializeChildren(CompoundTag tag, Document target) {
        List<Node> out = new ArrayList<>();
        ListTag children = tag.getList("children", Tag.TAG_COMPOUND);
        for (int i = 0; i < children.size(); i++) {
            Node child = deserialize(children.getCompound(i), target, 1);
            if (child != null) out.add(child);
        }
        return out;
    }

    /** 差分で挿入する部分木を {@code target} の節として組む（要素でも文字でもなければ null）。 */
    public static @Nullable Node deserializeSubtree(CompoundTag tag, Document target) {
        return deserialize(tag, target, 0);
    }

    private static @Nullable Node deserialize(CompoundTag tag, Document target, int depth) {
        if (depth > MAX_DEPTH) return null;
        String name = tag.getString("tag");
        if ("#text".equals(name)) return target.createTextNode(tag.getString("text"));
        if (name.isEmpty() || name.startsWith("#") || ROOT.equals(name)) return null;
        Element el = target.createElement(name);
        ListTag attrs = tag.getList("attrs", Tag.TAG_STRING);
        for (int i = 0; i + 1 < attrs.size(); i += 2) {
            try {
                el.setAttribute(attrs.getString(i), attrs.getString(i + 1));
            } catch (io.github.bulixengine.web.DOMException e) {
                // HTML の解析は受けるが setAttribute が断る名前（"<" を含むなど）は運ばない
            }
        }
        Node host = el instanceof HTMLTemplateElement t ? t.getContent() : el;
        ListTag children = tag.getList("children", Tag.TAG_COMPOUND);
        for (int i = 0; i < children.size(); i++) {
            Node child = deserialize(children.getCompound(i), target, depth + 1);
            if (child == null) continue;
            try {
                host.appendChild(child);
            } catch (io.github.bulixengine.web.DOMException e) {
                return el; // エンジンの入れ子の上限を超える子は運ばない（受け手の文書を壊さない）
            }
        }
        return el;
    }
}
