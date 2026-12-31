package com.nishiyu.enderframelib.devtest.container;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;

/**
 * コンテナのサンプルの画面（{@link SampleContainer}）。ページは {@link #PAGE}、大きさは {@link #WIDTH}×{@link #HEIGHT} の CSS px。
 * 枠の位置はページの {@code data-slot} が、ゴーストのドロップ先は {@code data-ghost-slot} が決める（MOD の {@code AbstractEnderContainerScreen} と
 * {@code WebRecipeViewerBridge}）。ゴーストのアイテムを受けたらクライアントのログへ {@code [efl_sample] ghost …} を出す。
 */
public class SampleContainerScreen extends AbstractEnderContainerScreen<SampleMenu> {
    /** ページ（devTest の資源 {@code assets/enderframelib/devtest/container_sample.html}）。 */
    public static final ResourceLocation PAGE = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "devtest/container_sample.html");
    public static final int WIDTH = 320;
    public static final int HEIGHT = 200;

    public SampleContainerScreen(SampleMenu menu, Inventory inventory, Component title) {
        this(menu, inventory, title, "devtest_container_" + menu.containerId);
    }

    /** セッションの名前を決めて開く（試験）。 */
    public SampleContainerScreen(SampleMenu menu, Inventory inventory, Component title, String sessionId) {
        super(menu, inventory, title, sessionId, WIDTH, HEIGHT);
        setHtmlResource(PAGE);
    }

    /** カーソルの下のアイテムの枠（無ければ null）。 */
    public @Nullable Slot pointed() { return hoveredSlot; }

    @Override
    protected void onWebGhostDrop(String elementId, Object ingredient, String resourceId) {
        EnderFrameLib.LOGGER.info("[efl_sample] ghost {} = {}", elementId, resourceId);
    }
}
