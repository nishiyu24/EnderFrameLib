package com.nishiyu.enderframelib.devtools.panel;

import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;

/** パネルの「ツール」のタブのボタンがすること。中身は、コマンドと同じもの（EF13-12）。Minecraft のスレッド。 */
public interface PanelTools {
    /**
     * ボタン {@code name}（{@code panel.html} の {@code tool:<name>}）を押した。
     *
     * @param say 答えの 1 行を、パネルに出す（後から何度呼んでもよい）
     */
    void run(String name, Consumer<Component> say);

    /** ボタンの見た目を決める値（{@code panel.html} の鍵 → 値）。ツールのタブを出している間、何度も聞く。 */
    Map<String, Object> state();
}
