package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.server.EnderFrameDataPackManager;
import com.nishiyu.enderframelib.server.UiOpener;
import com.nishiyu.enderframelib.server.state.UiIds;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * スクリプトが書いた、映すページ: 名前（{@code 'mypack:shop'}）、HTML の本文（{@code '<p>…</p>'}）か、大きさなどを添えた表
 * {@code {page: 'mypack:shop', width: 300, height: 200, id: 'shop'}}。
 *
 * @param name  ページの名前。本文なら null
 * @param html  本文。名前なら null
 * @param id    同じページを何人かで見るときの ID。無ければ null（見る人ごとに別のページ）
 * @param width CSS px。0 なら決めていない。{@code height} も同じ
 * @param zoom  画面に出したとき、プレイヤーが拡大・縮小できるか
 */
record PageRef(@Nullable ResourceLocation name, @Nullable String html, @Nullable String id, int width, int height, boolean zoom) {
    private static final Set<String> KEYS = Set.of("page", "html", "id", "width", "height", "zoom");
    private static final int MAX_SIZE = 4096;

    /** サーバーのスクリプトの書いたページ。書き方が違えば、スクリプトの行つきで投げる。サーバーに無いページは知らせる。 */
    static PageRef of(KubeJSContext cx, @Nullable Object written) { return ScriptCall.checked(cx, () -> read(cx, written)); }

    /** @throws IllegalArgumentException ページの書き方でない */
    static PageRef parse(@Nullable Object written) {
        return switch (ScriptValues.plain("page", written)) {
            case String text -> of(text, null, 0, 0, false);
            case Map<?, ?> spec -> of(spec);
            case null, default -> throw new IllegalArgumentException("a page is written as 'mypack:shop', '<p>some HTML</p>' or {page: 'mypack:shop', width: 300, height: 200}, not " + written);
        };
    }

    private static PageRef read(KubeJSContext cx, @Nullable Object written) {
        PageRef page = parse(written);
        if (page.name != null && !UiOpener.isOnServer(page.name)) {
            Set<String> known = EnderFrameDataPackManager.getAvailableShortIds().stream().filter(id -> id.getNamespace().equals(page.name.getNamespace()))
                    .map(ResourceLocation::toString).collect(Collectors.toCollection(TreeSet::new));
            ScriptCall.warn(cx, "The page '" + page.name + "' is not on the server, so only players who have it in a resource pack or a mod can see it. "
                    + "Pages of the server are files like kubejs/data/" + page.name.getNamespace() + "/enderframe_ui/" + page.name.getPath() + ".html"
                    + (known.isEmpty() ? "" : ". On the server: " + String.join(", ", known)));
        }
        return page;
    }

    private static PageRef of(Map<?, ?> spec) {
        for (Object key : spec.keySet()) {
            if (!KEYS.contains(String.valueOf(key))) throw new IllegalArgumentException("a page has no '" + key + "'. It can have " + new TreeSet<>(KEYS));
        }
        if ((spec.get("page") == null) == (spec.get("html") == null)) throw new IllegalArgumentException("a page needs either page: 'mypack:shop' or html: '<p>…</p>'");
        String id = spec.get("id") != null ? id(String.valueOf(spec.get("id"))) : null;
        int width = size(spec, "width"), height = size(spec, "height");
        Object zoom = spec.get("zoom");
        if (zoom != null && !(zoom instanceof Boolean)) throw new IllegalArgumentException("zoom is true when the player may zoom the page, or false, not " + zoom);
        if (spec.get("html") != null) return new PageRef(null, String.valueOf(spec.get("html")), id, width, height, Boolean.TRUE.equals(zoom));
        return of(String.valueOf(spec.get("page")), id, width, height, Boolean.TRUE.equals(zoom));
    }

    private static PageRef of(String text, @Nullable String id, int width, int height, boolean zoom) {
        if (text.stripLeading().startsWith("<")) return new PageRef(null, text, id, width, height, zoom);
        ResourceLocation name = ResourceLocation.tryParse(text.trim());
        if (name == null || !text.contains(":")) {
            throw new IllegalArgumentException("'" + text + "' is not the name of a page. Write 'mypack:shop' (small letters, digits, _ - . /), or HTML that starts with <");
        }
        return new PageRef(name, null, id, width, height, zoom);
    }

    /** @throws IllegalArgumentException ID に使えない字がある */
    static String id(String id) {
        if (!UiIds.isValid(id)) throw new IllegalArgumentException("'" + id + "' cannot be the id of a page. Use letters, digits and _ . : , / -, at most 128");
        return id;
    }

    private static int size(Map<?, ?> spec, String key) {
        Object value = spec.get(key);
        if (value == null) return 0;
        if (value instanceof Number number && number.intValue() >= 1 && number.intValue() <= MAX_SIZE) return number.intValue();
        throw new IllegalArgumentException(key + " is the size of the page in pixels, from 1 to " + MAX_SIZE + ", not " + value);
    }

    Ui ui() { return ui(id); }

    Ui ui(@Nullable String id) {
        return name != null ? new Ui.Datapack(name.toString(), width, height, id, zoom) : new Ui.Html(html, width, height, id, zoom);
    }

    /** ワールドに置くページの名前。サーバーを起動し直した後も読み直せるように、名前のあるものだけ。 */
    ResourceLocation placed() {
        if (name != null && UiOpener.isOnServer(name)) return name;
        throw new IllegalArgumentException("a page in the world has to be a file of the server, so that it can be shown again after a restart. Put it in kubejs/data/mypack/enderframe_ui/board.html and write 'mypack:board'");
    }
}
