package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.away;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.button;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.has;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.press;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.read;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.text;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.HudList;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/**
 * パネルの「ページ」のタブ（{@code known}。EF13-3）: 入っているページを探し、大きさと仮の値を決めて、画面と HUD に出し、コードをコピーする。手元のファイルのページと、自分の
 * ワールドのデータパックのページを、本物のキーとマウスで。
 */
final class KnownPagesCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String TRIAL = "devtools_trial", PAGE = "pages:devtest_known";
    private static final Path FILE = MC.gameDirectory.toPath().resolve("enderframelib/pages/devtest_known.html");

    private KnownPagesCheck() {}

    static void run() throws IOException {
        String clipboard = on(() -> MC.keyboardHandler.getClipboard());
        try {
            PanelCheck.shop();
            PanelCheck.f12();
            PanelCheck.opened();
            steps();
        } finally {
            doing(() -> MC.keyboardHandler.setClipboard(clipboard));
            PanelCheck.shut();
        }
    }

    /** パネルを出してから。終わったら、試したページは残さない。 */
    static void steps() throws IOException {
        Files.createDirectories(FILE.getParent());
        Files.writeString(FILE, """
                <title>Known</title><style>body{margin:0;background:#26313d;color:white;font:15px sans-serif;padding:10px} li{color:#9ad48a}</style>
                <h1 id=gold>{{gold}}</h1><ul data-for="g in goods"><li>{{g.name}} / {{g.price}}</li></ul><button id=buy onclick="server:buy:3">Buy</button>""");
        try {
            own();
            served();
        } finally {
            Files.deleteIfExists(FILE);
        }
    }

    private static String field(String selector) { return read(p -> p.dom().querySelector(selector) instanceof HTMLInputElement in ? in.getValue() : "", ""); }

    private static int rows() { return read(p -> p.dom().querySelectorAll("#known button").getLength(), 0); }

    /** 欄の字を {@code text} に替える。 */
    private static void type(String selector, String text) {
        press(selector);
        doing(() -> CompatCheck.key(InputConstants.KEY_END));
        for (int i = field(selector).length(); i > 0; i--) doing(() -> CompatCheck.key(InputConstants.KEY_BACKSPACE));
        until(() -> field(selector).isEmpty(), 2000);
        OnPage.type(text);
        until(() -> field(selector).equals(text), 3000);
    }

    private static String page(String id, String selector) {
        SessionContext page = ClientWebManager.getSession(id);
        if (page == null) return "";
        try {
            return page.ask(() -> page.dom().querySelector(selector) == null ? "" : page.dom().querySelector(selector).getTextContent().strip()).join();
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static boolean onScreen(String id) { return on(() -> MC.screen instanceof EnderScreen shown && shown.getWebSessionId().equals(id)); }

    private static void own() {
        button("tab:pages");
        say(until(() -> rows() > 3, 5000), "入っているページが並ぶ（%d 枚）: %s", rows(), text("#known"));
        away();
        shot("known-0-list");
        String before = on(() -> MC.screen == null ? "" : MC.screen.getClass().getName());
        type("#find", "known");
        say(field("#find").equals("known") && until(() -> rows() == 1, 3000), "本物のキーで探せる: 「%s」→ %s", field("#find"), text("#known"));
        say(on(() -> MC.screen == null ? "" : MC.screen.getClass().getName()).equals(before), "打った「e」や「k」で、画面は閉じず、替わらない");
        press("#known button");
        say(until(() -> has("#try") && text("#try").contains("gold") && text("#try").contains("goods"), 3000), "選ぶと、読む値が並ぶ: %s", text("#try"));
        type("[id^='give_k_gold/']", "12");
        type("#try_wide", "300");
        type("#try_high", "200");
        button("try:screen");
        say(until(() -> onScreen(TRIAL) && page(TRIAL, "#gold").equals("12"), 5000), "その大きさと値で、画面に出る: %s（%s）", page(TRIAL, "#gold"), size());
        say(size().equals("300×200"), "ページの大きさは、書いたとおり: %s", size());
        type("[id^='give_k_gold/']", "345");
        say(until(() -> page(TRIAL, "#gold").equals("345"), 3000), "打った値が、開いているページにすぐ出る: %s", page(TRIAL, "#gold"));
        button("try:fill");
        say(until(() -> page(TRIAL, "ul").contains("name 3 / price 3"), 3000), "サンプルの値で、一覧も埋まる: %s", page(TRIAL, "ul"));
        double[] buy = OnPage.at("#buy");
        OnPage.click(buy);
        say(until(() -> text("#try_said").contains("buy") && text("#try_said").contains("3"), 3000), "ページの操作は、サーバーへ送らずに見せる: %s", text("#try_said"));
        away();
        shot("known-1-trial");
        button("try:full");
        say(until(() -> onScreen(TRIAL) && !size().equals("300×200") && !size().equals("0×0") && page(TRIAL, "ul").contains("name 1"), 5000), "画面いっぱいに開き直しても、値は残る: %s", size());
        away();
        shot("known-2-full");
        button("try:java");
        say(clipboard().contains("Ui.datapack(\"" + PAGE + "\")") && clipboard().contains(".set(\"goods\", List.of(Map.of("), "Java をコピーできる: %s", clipboard());
        button("try:kubejs");
        say(clipboard().startsWith("EnderFrame.open(player, '" + PAGE + "').set({ "), "KubeJS をコピーできる: %s", clipboard());
        button("try:hud");
        say(until(() -> on(() -> HudList.shown().contains(TRIAL)), 5000) && !onScreen(TRIAL), "HUD に出せる");
        button("try:close");
        say(until(() -> ClientWebManager.getSession(TRIAL) == null, 3000), "閉じると、何も残らない");
    }

    /** 自分のワールドのデータパックのページは、サーバーが開く。 */
    private static void served() {
        type("#find", "data");
        List<String> found = read(p -> {
            List<String> keys = new ArrayList<>();
            for (var each : p.dom().querySelectorAll("#known button")) if (each instanceof Element row && row.getAttribute("onclick").startsWith("known:server/")) keys.add(row.getAttribute("onclick"));
            return keys;
        }, List.of());
        say(!found.isEmpty(), "データパックのページも並ぶ: %s", found);
        if (found.isEmpty()) return;
        button(found.getFirst());
        type("#try_wide", "320");
        type("#try_high", "180");
        button("try:screen");
        say(until(() -> on(() -> MC.screen instanceof EnderScreen shown && !shown.getWebSessionId().equals(TRIAL) && !shown.getWebSessionId().equals(PanelCheck.SHOP)), 8000), "データパックのページを開ける: %s",
                on(() -> MC.screen instanceof EnderScreen shown ? shown.getWebSessionId() : String.valueOf(MC.screen)));
        sleep(500);
        away();
        shot("known-3-served");
        button("try:close");
        say(until(() -> on(() -> MC.screen == null || !(MC.screen instanceof EnderScreen)), 5000), "閉じると、画面も閉じる");
    }

    private static String size() {
        SessionContext page = ClientWebManager.getSession(TRIAL);
        return page == null ? "" : page.width() + "×" + page.height();
    }

    private static String clipboard() { return on(() -> MC.keyboardHandler.getClipboard()); }
}
