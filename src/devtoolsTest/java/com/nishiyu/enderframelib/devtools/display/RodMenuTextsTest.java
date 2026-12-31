package com.nishiyu.enderframelib.devtools.display;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.LanguageFiles;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 制御棒のメニューは、サーバーが鍵だけを送り、見る人のゲームが訳す（EF5-6）。 */
class RodMenuTextsTest {

    /** 「自分」の欄を開いたメニュー（プレイヤーの持ち物もワールドも読まない）。 */
    private static String menu(boolean hud) {
        var ctx = new DisplayRodMenu.Context(DisplayRodMenu.Kind.AIR, Level.OVERWORLD, null, Vec3.ZERO, 0f);
        ctx.tab = DisplayRodMenu.Tab.SELF;
        ctx.selfHud = hud;
        ctx.notice = "notice.hud_cleared";
        return DisplayRodMenu.render(null, ctx);
    }

    /** ゲームの言語の文に訳して読んだページの文字。 */
    private static String read(String html, String language) {
        Map<String, String> texts = LanguageFiles.readDevTools(language);
        try (View v = BulixEngine.html(html).size(600, 400).manualTime()
                .i18n(key -> texts.getOrDefault(key, key)).build()) {
            v.frame(0, true);
            var doc = v.window().getDocument();
            return doc.getTitle() + "|" + doc.getElementById("root").getTextContent();
        }
    }

    @Test
    @DisplayName("サーバーのページに、訳す前の文は無い")
    void theServerSendsKeysOnly() {
        for (boolean hud : new boolean[] {false, true}) {
            String words = menu(hud).replaceAll("(?s)<style>.*?</style>", "").replaceAll("<[^>]*>", " ").replaceAll("\\{\\{i18n:enderframelib_devtools\\.rod\\.[a-z_.]+(?:, '[^']*')*}}", " ");
            assertFalse(words.matches("(?s).*\\p{L}{2,}.*"), words);
        }
    }

    @Test
    @DisplayName("同じページが、見る人の言語で出る")
    void everyViewerReadsTheirOwnLanguage() {
        String ja = read(menu(true), "ja_jp"), en = read(menu(true), "en_us");
        for (String wanted : List.of("ディスプレイ制御棒|", "HUD を消しました。", "空アイテム", "HUD に出す", "操作はできません", "サイト (0)")) assertTrue(ja.contains(wanted), wanted + ": " + ja);
        for (String wanted : List.of("Display Control Rod|", "Cleared the HUD.", "Blank item", "HUD overlay", "Sites (0)")) assertTrue(en.contains(wanted), wanted + ": " + en);
        for (String page : List.of(ja, en)) assertFalse(page.contains("{{") || page.contains("enderframelib_devtools."), page);
    }

    @Test
    @DisplayName("カンマのある位置と、サイトの ID が、文の中の決まった所に入る")
    void valuesKeepTheirPlace() {
        String html = "<html><body><div id=root>" + DisplayRodMenu.text("block", new BlockPos(1, -60, 8).toShortString()) + "/"
                + DisplayRodMenu.text("block.shows", "minecraft:menu/shop", 3, 2) + "</div></body></html>";
        assertEquals("|ディスプレイブロック 1, -60, 8/minecraft:menu/shop — 3×2 ブロック", read(html, "ja_jp"));
        assertEquals("|Display block 1, -60, 8/minecraft:menu/shop — 3×2 blocks", read(html, "en_us"));
    }
}
