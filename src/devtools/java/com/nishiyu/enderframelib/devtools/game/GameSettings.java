package com.nishiyu.enderframelib.devtools.game;

import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.devtools.window.SharedWindow;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;

/** ツールが変えた、プレイヤーの設定。終わったら、全て戻す。Minecraft のスレッドで使う。 */
public final class GameSettings {
    /** 戻す仕事。{@code value} は設定の値、{@code show} は、その値を今のゲームに出すこと。 */
    private record Back(Runnable value, Runnable show) {}

    /** 変えた設定の名前 → 初めの値へ戻す仕事。 */
    private final Map<String, Back> undo = new LinkedHashMap<>();

    private static Minecraft mc() { return Minecraft.getInstance(); }

    private void change(String name, Runnable value, Runnable show) { undo.putIfAbsent(name, new Back(value, show)); }

    /** 窓が前に無くても、止まらず、描く回数も落とさない。 */
    void keepRunning() {
        if (undo.containsKey("running")) return;
        var options = mc().options;
        boolean before = options.pauseOnLostFocus;
        Runnable drawing = Worlds.keepDrawing();
        options.pauseOnLostFocus = false;
        change("running", () -> {
            options.pauseOnLostFocus = before;
            drawing.run();
        }, () -> {});
    }

    /** GUI の大きさ（0 なら自動）。 */
    void guiScale(int scale) {
        Minecraft mc = mc();
        int before = mc.options.guiScale().get();
        // 設定に入れると、今の窓に入る大きさまで下がる。元の値は、そのまま書く
        change("guiScale", () -> Inside.set(OptionInstance.class, "value", mc.options.guiScale(), before), () -> mc.resizeDisplay());
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }

    void window(int width, int height) {
        var window = mc().getWindow();
        if (window.isFullscreen()) throw new PageHands.Missed("The game is in full screen, so its window has no size to change.");
        int w = SharedWindow.of(window).enderframelib$units(), h = window.getScreenHeight();
        change("window", () -> {}, () -> window.setWindowed(w, h));
        window.setWindowed(width, height);
    }

    /** 言語 {@code code}（{@code ja_jp}）。文は、資源を読み直すと替わる。 */
    void language(String code) {
        Minecraft mc = mc();
        if (!mc.getLanguageManager().getLanguages().containsKey(code)) throw new PageHands.Missed("There is no language " + code + ". Examples: en_us, ja_jp.");
        String before = mc.getLanguageManager().getSelected();
        change("language", () -> speak(before), mc::reloadResourcePacks);
        speak(code);
    }

    private static void speak(String code) {
        mc().getLanguageManager().setSelected(code);
        mc().options.languageCode = code;
    }

    /**
     * 全て戻し、設定のファイルにも書く（設定の画面を閉じると、Minecraft が、変えた値を書いているため）。
     *
     * @param show 今のゲームにも出すか（ゲームが終わるところなら、値だけ戻す）
     */
    public void restore(boolean show) {
        if (undo.isEmpty()) return;
        List<Back> all = List.copyOf(undo.values());
        undo.clear();
        all.forEach(back -> back.value.run());
        mc().options.save();
        if (show) all.forEach(back -> back.show.run());
    }
}
