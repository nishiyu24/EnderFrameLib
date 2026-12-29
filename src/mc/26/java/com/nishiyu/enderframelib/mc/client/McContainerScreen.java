package com.nishiyu.enderframelib.mc.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;

/** 品物の枠のある画面を、1.21.1 の形のメソッドで書けるようにする（{@link McScreen} と同じ）。 */
public abstract class McContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    /** 画面の大きさ。26 の同じ名前の欄は、作った後に変えられない。 */
    protected int imageWidth = 176, imageHeight = 166;

    protected McContainerScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    /** 窓の中での大きさ（ほかの MOD が画面の横に描くとき）。 */
    public int getXSize() { return imageWidth; }

    public int getYSize() { return imageHeight; }

    // ------------------------------------------------------------------ 描画

    @Override
    public final void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
    }

    public void renderBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        renderBg(graphics, partialTick, mouseX, mouseY);
    }

    protected abstract void renderBg(GuiGraphicsExtractor graphics, float partialTick, int mouseX, int mouseY);

    @Override
    public final void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        inWindow.set(graphics.pose());
        windowMouseX = mouseX;
        windowMouseY = mouseY;
        render(graphics, mouseX, mouseY, partialTick);
        typing.frame();
    }

    /** 枠の品物と、手に持った品物。 */
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractContents(graphics, mouseX, mouseY, partialTick);
        others(graphics, partialTick);
        super.extractCarriedItem(graphics, mouseX, mouseY);
    }

    /** 窓の座標の姿勢と、窓の座標のマウス（{@code render} は、頁の倍率を掛けた値で呼ばれる）。 */
    private final Matrix3x2f inWindow = new Matrix3x2f();
    private int windowMouseX, windowMouseY;

    /** ほかの MOD が画面の上に描く段（JEI の一覧など）。品物の枠のある画面では、Minecraft ではなく画面が知らせる。 */
    private void others(GuiGraphicsExtractor graphics, float partialTick) {
        graphics.pose().pushMatrix();
        graphics.pose().set(inWindow);
        NeoForge.EVENT_BUS.post(new ScreenEvent.Render.Foreground(this, graphics, windowMouseX, windowMouseY, partialTick));
        graphics.pose().popMatrix();
    }

    protected void renderTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected final void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        renderLabels(graphics, mouseX, mouseY);
    }

    protected void renderLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractLabels(graphics, mouseX, mouseY);
    }

    /** 画面の外で離したか（外なら、手に持った品物を捨てる）。 */
    @Override
    protected boolean hasClickedOutside(double x, double y, int left, int top) {
        return x < left || y < top || x >= left + imageWidth || y >= top + imageHeight;
    }

    // ------------------------------------------------------------------ 入力: 26 の知らせを、1.21.1 の形のメソッドへ渡す

    /** 今のマウスの知らせの、1.21.1 の形では渡らない値。 */
    private boolean doubleClick;
    private int mouseModifiers;

    @Override
    public final boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        mouseModifiers = event.modifiers();
        this.doubleClick = doubleClick;
        return mouseClicked(event.x(), event.y(), McKeys.button(event.button()));
    }

    public boolean mouseClicked(double x, double y, int button) {
        return super.mouseClicked(at(x, y, button), doubleClick);
    }

    @Override
    public final boolean mouseReleased(MouseButtonEvent event) {
        mouseModifiers = event.modifiers();
        return mouseReleased(event.x(), event.y(), McKeys.button(event.button()));
    }

    public boolean mouseReleased(double x, double y, int button) {
        return super.mouseReleased(at(x, y, button));
    }

    @Override
    public final boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        mouseModifiers = event.modifiers();
        return mouseDragged(event.x(), event.y(), McKeys.button(event.button()), dx, dy);
    }

    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return super.mouseDragged(at(x, y, button), dx, dy);
    }

    private MouseButtonEvent at(double x, double y, int button) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(McKeys.minecraftButton(button), mouseModifiers));
    }

    @Override
    public final boolean keyPressed(KeyEvent event) {
        return keyPressed(McKeys.key(event), McKeys.scancode(event), McKeys.modifiers(event.modifiers()));
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return super.keyPressed(McKeys.event(keyCode, scanCode, modifiers));
    }

    @Override
    public final boolean keyReleased(KeyEvent event) {
        return keyReleased(McKeys.key(event), McKeys.scancode(event), McKeys.modifiers(event.modifiers()));
    }

    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return super.keyReleased(McKeys.event(keyCode, scanCode, modifiers));
    }

    @Override
    public final boolean charTyped(CharacterEvent event) {
        boolean taken = false;
        for (char c : Character.toChars(event.codepoint())) taken |= charTyped(c, 0);
        return taken;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        return super.charTyped(new CharacterEvent(codePoint));
    }

    // ------------------------------------------------------------------ 文字の欄

    private final McTyping typing = new McTyping(this);

    @Override
    public boolean preeditUpdated(@Nullable PreeditEvent event) {
        return typing.composing(event) || super.preeditUpdated(event);
    }

    @Override
    public void removed() {
        typing.end();
        super.removed();
    }

    // ------------------------------------------------------------------ 大きさ

    @Override
    public final void resize(int width, int height) {
        resize(minecraft, width, height);
    }

    public void resize(Minecraft minecraft, int width, int height) {
        super.resize(width, height);
    }
}
