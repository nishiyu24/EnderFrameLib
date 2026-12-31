package com.nishiyu.enderframelib.client;

import io.github.bulixengine.host.EditState;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.FocusInfo;
import io.github.bulixengine.host.ViewInput;
import org.jetbrains.annotations.Nullable;

/**
 * ページの入力の状態のコピー。論理の側が仕事を 1 つ終えるたびにコピーし、Minecraft のスレッドはこれだけを読む（{@link SessionContext#inputState}）。
 *
 * <p>{@code view.input()} に Minecraft のスレッドから直接聞くと、答える間だけ Minecraft のスレッドがビューの列を受け持つ。そこへ論理の側が渡した
 * 入力は Minecraft のスレッドで動き、Minecraft の列で待っている古い値を追い越す（EF2-19）。</p>
 *
 * @param focus フォーカスのある要素（無ければ null）
 * @param held  押下を握っている要素（無ければ null）
 * @param edit  フォーカスのある欄の編集の状態（欄でなければ null）
 */
public record InputState(@Nullable FocusInfo focus, @Nullable ElementHandle held, @Nullable EditState edit) {

    InputState() { this(null, null, null); }

    /** 今の状態（論理の側）。 */
    static InputState of(ViewInput input) {
        FocusInfo focus = input.focus().orElse(null);
        return new InputState(focus, input.pointerCapture().orElse(null), focus != null && focus.textEntry() ? input.edit().orElse(null) : null);
    }

    /** 文字の欄を編集しているか。 */
    public boolean editing() { return focus != null && focus.textEntry(); }
}
