package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** サーバーか、クライアントの API が開いた頁を出す画面。画面に題が無いので、頁の題（{@code <title>}）を読み上げる。 */
public final class UiScreen extends AbstractEnderScreen {
    private final @Nullable String html;
    /** 開いたときの読み上げを、頁が届くまで待たせている。 */
    private boolean waiting;

    /** @param html 手元の頁（サーバーの頁なら null） */
    public UiScreen(String sessionId, int width, int height, @Nullable String html) {
        super(Component.translatable("enderframelib.screen.page"), sessionId, width, height);
        this.html = html;
    }

    @Override
    protected @Nullable String buildInitialHtml() {
        return html;
    }

    @Override
    public @NotNull Component getNarrationMessage() {
        String page = support().pageTitle();
        return page != null && !page.isEmpty() ? Component.literal(page) : super.getNarrationMessage();
    }

    @Override
    public void triggerImmediateNarration(boolean onlyNarrateNew) {
        waiting = support().pageTitle() == null;
        if (!waiting) super.triggerImmediateNarration(onlyNarrateNew);
    }

    @Override
    public void handleDelayedNarration() {
        if (waiting && support().pageTitle() != null) triggerImmediateNarration(false);
        super.handleDelayedNarration();
    }
}
