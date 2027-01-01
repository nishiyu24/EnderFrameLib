package com.nishiyu.enderframelib.client;

import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

/** {@code <mc-entity>} が、どのエンティティを指すか。 */
public final class EntitySpecs {
    private static final String SELF = "@self";

    private EntitySpecs() {}

    /** {@code entity="…"}（無ければ {@code src}、どちらも無ければ自分）のエンティティの指定。{@code entity:} の接頭辞は外す。 */
    public static String of(Function<String, @Nullable String> attribute) {
        String written = attribute.apply("entity");
        if (written == null) written = attribute.apply("src");
        String spec = written != null ? written.trim() : "";
        if (spec.startsWith("entity:")) spec = spec.substring(7).trim();
        return spec.isEmpty() ? SELF : spec;
    }

    /** 見ている人自身か。ほかのエンティティは、ページのために作ったもので、自分からは動かない。 */
    public static boolean isSelf(String spec) { return SELF.equalsIgnoreCase(spec); }
}
