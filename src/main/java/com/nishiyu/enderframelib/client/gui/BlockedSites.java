package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.api.client.ScreenState;
import com.nishiyu.enderframelib.api.config.ConfigTexts;
import com.nishiyu.enderframelib.client.media.Refusal;
import com.nishiyu.enderframelib.client.media.RefusalReason;
import io.github.bulixengine.host.NetworkPolicy;
import io.github.bulixengine.web.Window;
import java.util.Arrays;
import java.util.List;
import net.minecraft.locale.Language;

/**
 * この MOD の設定の画面の上に、ページが使おうとして止めたサイトを並べる（EF5-3）。押すと、そのサイトだけを許すように下書きを変える。保存するまで効かない。
 *
 * @param refused 止めたもの（名前に使える文字だけ。{@link Refusal}）
 */
public record BlockedSites(List<Refusal> refused) {
    static final String ACTION = "allow_media:";

    /** 設定の画面に足す HTML（止めたものが無ければ空）。 */
    String html() {
        if (refused.isEmpty()) return "";
        StringBuilder html = new StringBuilder("<details id=\"blocked_media\" class=\"cfg-category\" open=\"true\"><summary class=\"cfg-summary\">" + text("title") + "</summary>");
        for (Refusal r : refused) {
            boolean youtube = r.why() == RefusalReason.YOUTUBE;
            html.append("<div class=\"cfg-row\"><div class=\"cfg-label-col\"><div class=\"cfg-label\">").append(youtube ? text("youtube") : r.site())
                    .append("</div><div class=\"cfg-desc\">")
                    .append(text(youtube ? "youtube.text" : "site"))
                    .append("</div></div><div class=\"cfg-control-col\"><button type=\"button\" class=\"cfg-allow-btn mc-btn\" id=\"").append(buttonId(r.site()))
                    .append("\" aria-label=\"").append(text("allow")).append(" ").append(r.site())
                    .append("\" onclick=\"").append(ACTION).append(r.site()).append("\">").append(text("allow")).append("</button></div></div>");
        }
        return html.append("</details>").toString();
    }

    private static String text(String key) {
        return ConfigTexts.html(Language.getInstance().getOrDefault("enderframelib.blocked." + key));
    }

    /** {@code site} を許すように、下書き {@code draft} を変える。 */
    void allow(String site, ScreenState draft) {
        Refusal refusal = refused.stream().filter(r -> r.site().equals(site)).findFirst().orElse(null);
        if (refusal == null) return;
        // 外部のメディアを許して一覧が空なら、どのサイトも許している
        boolean everySite = draft.getBoolean("enableExternalWebMedia") && draft.get("allowedMediaDomains").isBlank();
        draft.set("enableExternalWebMedia", true);
        if (refusal.why() == RefusalReason.YOUTUBE) draft.set("allowYtDlp", true);
        if (everySite) return;
        if (refusal.why() == RefusalReason.YOUTUBE) {
            for (String needed : List.of(Refusal.YOUTUBE_SITE, "youtu.be", Refusal.YOUTUBE_STREAMS)) add(needed, draft);
        } else {
            add(site, draft);
        }
    }

    private static void add(String site, ScreenState draft) {
        String listed = draft.get("allowedMediaDomains").trim();
        if (Arrays.stream(listed.split(",")).anyMatch(rule -> NetworkPolicy.matchesDomain(rule, site))) return;
        draft.set("allowedMediaDomains", listed.isEmpty() ? site : listed + ", " + site);
    }

    /** 押した後の見た目（論理の側）。 */
    static void markAllowed(String site, Window window) {
        var button = window.getDocument().getElementById(buttonId(site));
        if (button == null) return;
        button.setAttribute("disabled", "");
        button.removeAttribute("aria-label");
        button.setTextContent(Language.getInstance().getOrDefault("enderframelib.blocked.allowed"));
    }

    static String buttonId(String site) { return "allow_" + site; }
}
