package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PackPages;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.resource.SourcedText;
import com.nishiyu.enderframelib.server.EnderFrameDataPackManager;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * 入っているページ 1 枚（EF13-3）。開いているかは問わない。
 *
 * @param name   ページの名前（{@code mymod:shop}）
 * @param server サーバーのデータパックのページか（でなければ、手元のファイル）
 * @param from   どこのファイルか（パックの ID・フォルダーの場所）
 */
public record KnownPage(String name, boolean server, String from) {
    /** ゲームのフォルダーに置いたページの {@link #from}。 */
    static final String FOLDER = "enderframelib/pages";
    static final String DATA = "data";

    /** 同じ名前のページが、手元とサーバーの両方にあっても、違う字。 */
    public String key() { return (server ? "server/" : "client/") + name; }

    /**
     * 全てのページ（名前の順）。
     *
     * @param packs  手元の資源
     * @param served サーバーのページの名前（別の PC のサーバーなら分からないので、空）
     */
    public static List<KnownPage> all(ResourceManager packs, PageFolder folder, Collection<ResourceLocation> served) {
        List<KnownPage> all = new ArrayList<>();
        Set<ResourceLocation> placed = Set.copyOf(folder.pages());
        placed.forEach(page -> all.add(new KnownPage(page.toString(), false, FOLDER)));
        PackPages.of(packs).forEach((name, pack) -> { if (!PageFolder.names(name)) all.add(new KnownPage(name, false, pack)); });
        for (ResourceLocation page : served) if (!placed.contains(page)) all.add(new KnownPage(page.toString(), true, DATA));
        all.sort(Comparator.comparing(KnownPage::name).thenComparing(KnownPage::server));
        return all;
    }

    /** 今の HTML（無ければ空）。 */
    public String html() {
        if (server) {
            String html = EnderFrameDataPackManager.getHtml(name);
            return html == null ? "" : html;
        }
        SourcedText placed = McResourceText.folder().text(name);
        return (placed.isEmpty() ? McResourceText.find(name.replaceFirst(":", ":enderframe_ui/") + ".html") : placed).text();
    }

    /** このページの HTML が読む値の名前（一覧なら、行の項目の名前つき。書いてある順）。 */
    public Map<String, Set<String>> needs() {
        String html = html();
        return html.isEmpty() ? Map.of() : PageNeeds.of(html);
    }
}
