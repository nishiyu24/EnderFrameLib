package com.nishiyu.enderframelib.network;

import com.nishiyu.enderframelib.core.dom.node.NodeBuild;
import com.nishiyu.enderframelib.core.dom.node.HtmlDocument;
import com.nishiyu.enderframelib.core.dom.node.HtmlElement;
import com.nishiyu.enderframelib.core.dom.node.HtmlText;
import com.nishiyu.enderframelib.core.dom.node.NodeType;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.dom.node.HtmlText;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.Map;

@org.jetbrains.annotations.ApiStatus.Internal
public class HtmlNodeSerializer {

    private static final int MAX_DEPTH = 256;

    public static CompoundTag serialize(HtmlNode node) {
        if (node == null) return new CompoundTag();
        CompoundTag tag = serializeNode(node);
        // 鍵（明示 id の無い節の ~番号）をクライアントでも揃えるため、番号と静的領域の大きさを運ぶ
        tag.putInt("nstatic", node.staticNodeCount());
        return tag;
    }

    private static CompoundTag serializeNode(HtmlNode node) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("nid", node.nodeId());
        tag.putString("tag", node.tag != null ? node.tag : "");
        // 空のキーは書かない（deserialize は欠けたキーを空として読むので、古いクライアントとも互換）
        String id = node.getId();
        if (id != null && !id.isEmpty()) tag.putString("id", id);
        if (node.text() != null && !node.text().isEmpty()) tag.putString("text", node.text());

        java.util.List<String> classes = node.getClasses();
        if (!classes.isEmpty()) {
            ListTag classesTag = new ListTag();
            for (String c : classes) classesTag.add(StringTag.valueOf(c));
            tag.put("classes", classesTag);
        }

        if (node.hasAttributes()) {
            CompoundTag attrsTag = new CompoundTag();
            for (int i = 0, c = node.attributeCount(); i < c; i++) {
                attrsTag.putString(node.attributeName(i), node.attributeValue(i));
            }
            tag.put("attrs", attrsTag);
        }

        HtmlNode childHost = childHost(node);
        if (!childHost.children().isEmpty()) {
            ListTag childrenTag = new ListTag();
            for (HtmlNode child : childHost.children()) {
                childrenTag.add(serializeNode(child));
            }
            tag.put("children", childrenTag);
        }

        return tag;
    }

    /** {@code template} の中身は要素の子ではなく content に直列化する。 */
    private static HtmlNode childHost(HtmlNode node) {
        return node instanceof HtmlElement el && el.isTemplateElement() ? el.getContent() : node;
    }

    /** 文書の全体（{@link #serialize} の出力）を戻す。最上位なら運ばれた番号（{@code nid}・{@code nstatic}）で鍵の番号も戻す。 */
    public static HtmlNode deserialize(CompoundTag tag, HtmlNode parent) {
        java.util.Map<HtmlNode, Integer> numbers = new java.util.IdentityHashMap<>();
        HtmlNode node = deserialize(tag, parent, 0, numbers);
        if (parent == null && tag.contains("nstatic")) {
            node.restoreNodeIds(n -> numbers.getOrDefault(n, -1), tag.getInt("nstatic"));
        }
        return node;
    }

    /**
     * 差分で挿入する部分木（{@code DomMutationRecord#insertChild} の子）を戻す。節・属性・子・テンプレート・深さの上限は {@link #deserialize}
     * と同じ再帰で読み、運ばれた番号（{@code nid}・{@code nstatic}）は使わない: 文書全体の番号の戻しを差分の挿入へ当てると、挿入先の文書の
     * 番号と食い違う（挿入した節の番号は挿入先の文書が振る）。M6a-7 C1 で {@code DomMutationRecord} の中の同じ再帰の写しを消した。
     */
    public static HtmlNode deserializeSubtree(CompoundTag tag) {
        return deserialize(tag, null, 0, null);
    }

    /**
     * 親の無い最上位の {@code root} は文書そのもの。生きた {@link HtmlDocument}（id の索引・イベントの送り先・所有者の既定を持つ）に
     * 戻さないと、サーバー駆動の文書がクライアントのコードから {@code Document} として触れない。
     */
    private static boolean isDocumentRoot(String tagName, HtmlNode parent, int depth) {
        return depth == 0 && parent == null && "root".equals(tagName);
    }

    private static HtmlNode deserialize(CompoundTag tag, HtmlNode parent, int depth, java.util.Map<HtmlNode, Integer> numbers) {
        if (depth > MAX_DEPTH) {
            // 深すぎるネストはスタックオーバーフロー攻撃とみなし、ダミーを返して再帰を打ち切る
            return new HtmlNode("div");
        }

        String tagName = tag.getString("tag");
        HtmlNode node = "#text".equals(tagName)
                ? new HtmlText(tag.getString("text"))
                : isDocumentRoot(tagName, parent, depth) ? new HtmlDocument() : new HtmlElement(tagName);
        node.setId(tag.getString("id"));
        if (numbers != null && tag.contains("nid")) numbers.put(node, tag.getInt("nid"));
        NodeBuild.writeText(node, tag.getString("text"));
        NodeBuild.linkParent(node, parent);

        ListTag classesTag = tag.getList("classes", Tag.TAG_STRING);
        for (int i = 0; i < classesTag.size(); i++) {
            node.addClass(classesTag.getString(i));
        }

        CompoundTag attrsTag = tag.getCompound("attrs");
        for (String key : attrsTag.getAllKeys()) {
            NodeBuild.putAttribute(node, key, attrsTag.getString(key));
        }

        ListTag childrenTag = tag.getList("children", Tag.TAG_COMPOUND);
        HtmlNode childHost = childHost(node);
        for (int i = 0; i < childrenTag.size(); i++) {
            NodeBuild.appendChild(childHost, deserialize(childrenTag.getCompound(i), childHost, depth + 1, numbers));
        }

        return node;
    }
}
