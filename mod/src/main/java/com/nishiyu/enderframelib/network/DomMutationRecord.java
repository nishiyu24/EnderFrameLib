package com.nishiyu.enderframelib.network;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * WHATWG MutationRecord に相当する、サーバーからクライアントへ送信される
 * 単一の DOM 変異レコード。
 *
 * <p>仮想 DOM や全ツリー差分突き合わせを介さず、実 DOM ノードへ直接適用される。</p>
 */
public final class DomMutationRecord {

    public enum Type {
        TEXT,
        ATTRIBUTE,
        STYLE,
        CLASS,
        INSERT_CHILD,
        REMOVE_CHILD,
        INNER_HTML
    }

    private final Type type;
    private final String targetId;
    private final String name;
    private final String value;
    private final String mode;
    private final CompoundTag childTag;
    private final String referenceId;

    public DomMutationRecord(Type type, String targetId, @Nullable String name, @Nullable String value,
                             @Nullable String mode, @Nullable CompoundTag childTag, @Nullable String referenceId) {
        this.type = Objects.requireNonNull(type, "type must not be null");
        this.targetId = targetId != null ? targetId : "";
        this.name = name != null ? name : "";
        this.value = value != null ? value : "";
        this.mode = mode != null ? mode : "";
        this.childTag = childTag;
        this.referenceId = referenceId != null ? referenceId : "";
    }

    public Type getType() {
        return type;
    }

    public String getTargetId() {
        return targetId;
    }

    public String getName() {
        return name;
    }

    public String getValue() {
        return value;
    }

    public String getMode() {
        return mode;
    }

    @Nullable
    public CompoundTag getChildTag() {
        return childTag;
    }

    public String getReferenceId() {
        return referenceId;
    }

    // --- 便利ファクトリ ---

    public static DomMutationRecord text(String targetId, String text) {
        return new DomMutationRecord(Type.TEXT, targetId, null, text, null, null, null);
    }

    public static DomMutationRecord attribute(String targetId, String name, @Nullable String value, boolean remove) {
        return new DomMutationRecord(Type.ATTRIBUTE, targetId, name, value, remove ? "remove" : "set", null, null);
    }

    public static DomMutationRecord style(String targetId, String property, String value) {
        return new DomMutationRecord(Type.STYLE, targetId, property, value, null, null, null);
    }

    public static DomMutationRecord className(String targetId, String className, String mode) {
        return new DomMutationRecord(Type.CLASS, targetId, null, className, mode, null, null);
    }

    public static DomMutationRecord insertChild(String parentId, @Nullable String referenceId, CompoundTag childTag) {
        return new DomMutationRecord(Type.INSERT_CHILD, parentId, null, null, null, childTag, referenceId);
    }

    public static DomMutationRecord removeChild(String parentId, String childId) {
        return new DomMutationRecord(Type.REMOVE_CHILD, parentId, null, childId, null, null, null);
    }

    public static DomMutationRecord innerHtml(String targetId, String htmlFragment) {
        return new DomMutationRecord(Type.INNER_HTML, targetId, null, htmlFragment, null, null, null);
    }

    // --- NBT 相互変換 ---

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Type", type.name());
        tag.putString("TargetId", targetId);
        if (!name.isEmpty()) tag.putString("Name", name);
        if (!value.isEmpty()) tag.putString("Value", value);
        if (!mode.isEmpty()) tag.putString("Mode", mode);
        if (childTag != null) tag.put("ChildTag", childTag);
        if (!referenceId.isEmpty()) tag.putString("RefId", referenceId);
        return tag;
    }

    public static DomMutationRecord fromTag(CompoundTag tag) {
        String typeStr = tag.getString("Type");
        Type type;
        try {
            type = Type.valueOf(typeStr);
        } catch (IllegalArgumentException e) {
            // 互換性フォールバック: 旧パッチ形式の Op 名
            String op = tag.getString("Op");
            type = switch (op) {
                case "text" -> Type.TEXT;
                case "attr" -> Type.ATTRIBUTE;
                case "style" -> Type.STYLE;
                case "add_class", "remove_class", "toggle_class" -> Type.CLASS;
                case "inner_html" -> Type.INNER_HTML;
                case "remove_node" -> Type.REMOVE_CHILD;
                default -> Type.TEXT;
            };
        }

        String targetId = tag.contains("TargetId") ? tag.getString("TargetId") : "";
        String name = tag.contains("Name") ? tag.getString("Name") : tag.getString("Key");
        String value = tag.getString("Value");
        String mode = tag.getString("Mode");
        if (mode.isEmpty() && tag.contains("Remove") && tag.getBoolean("Remove")) {
            mode = "remove";
        }
        if (mode.isEmpty() && tag.contains("Op")) {
            String op = tag.getString("Op");
            if (op.endsWith("_class")) {
                mode = op.substring(0, op.indexOf('_'));
            }
        }
        CompoundTag childTag = tag.contains("ChildTag") ? tag.getCompound("ChildTag") : null;
        String refId = tag.getString("RefId");

        return new DomMutationRecord(type, targetId, name, value, mode, childTag, refId);
    }

    /**
     * この変異レコードを文書 {@code document} に公開の DOM で適用する（宛先は id。M6f-7E で公開の DOM にした）。
     *
     * @return 変わった要素（宛先。子を外したときは親。何も変わらなければ null）
     */
    public @Nullable Element applyTo(@Nullable Document document) {
        if (document == null) return null;
        Element target = targetId.isEmpty() ? null : document.getElementById(targetId);
        if (target == null && type != Type.REMOVE_CHILD) return null;
        switch (type) {
            case TEXT -> {
                if (Objects.equals(target.getTextContent(), value)) return null;
                target.setTextContent(value);
            }
            case ATTRIBUTE -> {
                boolean remove = "remove".equalsIgnoreCase(mode);
                String prev = target.getAttribute(name);
                if (remove ? prev == null : Objects.equals(prev, value)) return null;
                if (remove) target.removeAttribute(name);
                else target.setAttribute(name, value);
            }
            case STYLE -> {
                if (value.isEmpty()) target.getStyle().removeProperty(name);
                else target.getStyle().setProperty(name, value);
            }
            case CLASS -> {
                var list = target.getClassList();
                switch (mode.toLowerCase(java.util.Locale.ROOT)) {
                    case "remove" -> {
                        if (!list.contains(value)) return null;
                        list.remove(value);
                    }
                    case "toggle" -> list.toggle(value);
                    default -> {
                        if (list.contains(value)) return null;
                        list.add(value);
                    }
                }
            }
            case INSERT_CHILD -> {
                Node child = childTag != null ? HtmlNodeSerializer.deserializeSubtree(childTag, document) : null;
                if (child == null) return null;
                Element ref = referenceId.isEmpty() ? null : document.getElementById(referenceId);
                target.insertBefore(child, ref != null && ref.getParentNode() == target ? ref : null);
            }
            case REMOVE_CHILD -> {
                Element child = value.isEmpty() ? target : document.getElementById(value);
                if (child == null) return null;
                Element parent = child.getParentElement();
                child.remove();
                return parent != null ? parent : target;
            }
            case INNER_HTML -> target.setInnerHTML(value);
        }
        return target;
    }
}
