package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** サーバーか、クライアントの API が開いたページを出す画面。画面に題が無いので、ページの題（{@code <title>}）を読み上げる。 */
public final class UiScreen extends AbstractEnderScreen {
    private final @Nullable String html;
    private final PageTitle pageTitle = new PageTitle(support());

    /**
     * @param html     手元のページ（サーバーのページなら null）
     * @param zoomable プレイヤーが拡大・縮小できるか
     */
    public UiScreen(String sessionId, int width, int height, @Nullable String html, boolean zoomable) {
        super(Component.translatable("enderframelib.screen.page"), sessionId, width, height);
        this.html = html;
        if (zoomable) allowZoom();
    }

    @Override
    protected @Nullable String buildInitialHtml() {
        return html;
    }

    @Override
    public @NotNull Component getNarrationMessage() { return pageTitle.or(super.getNarrationMessage()); }

    @Override
    public void triggerImmediateNarration(boolean onlyNarrateNew) {
        if (pageTitle.ask()) super.triggerImmediateNarration(onlyNarrateNew);
    }

    @Override
    public void handleDelayedNarration() {
        if (pageTitle.arrived()) triggerImmediateNarration(false);
        super.handleDelayedNarration();
    }
}
