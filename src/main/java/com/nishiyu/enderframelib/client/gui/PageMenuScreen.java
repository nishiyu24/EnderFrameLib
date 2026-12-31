package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.menu.PageContainerMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.NotNull;

/** アイテムの枠のあるページ（{@code PageMenu}。EF11-3）の画面。ページの 1 CSS px を GUI の 1 単位にし、窓に入らないときだけ縮める。 */
public final class PageMenuScreen extends AbstractEnderContainerScreen<PageContainerMenu> {
    private final PageTitle pageTitle = new PageTitle(support());

    public PageMenuScreen(PageContainerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, menu.sessionId(), menu.width(), menu.height());
    }

    @Override
    protected void updateViewportTransform() {
        setViewportMarginRatio(Math.max((float) menu.width() / width, (float) menu.height() / height));
        super.updateViewportTransform();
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
