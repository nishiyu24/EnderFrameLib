package com.nishiyu.enderframelib.mc.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

/** 画面を、1.21.1 の形のメソッド（{@code render}・座標とボタンの入力）で書けるようにする。 */
public abstract class McScreen extends Screen {
    /** キーの設定の画面の、この MOD の見出し。 */
    public static final KeyMapping.Category KEYS = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(EnderFrameLib.MODID, "keys"));

    protected McScreen(Component title) {
        super(title);
    }

    // ------------------------------------------------------------------ 描画: 背景は、1.21.1 と同じに render の中から頼まれたときだけ描く

    @Override
    public final void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

    public void renderBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public final void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        render(graphics, mouseX, mouseY, partialTick);
        typing.frame();
    }

    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    // ------------------------------------------------------------------ 入力: 26 の知らせを、1.21.1 の形のメソッドへ渡す

    private MouseButtonEvent mouse;
    private boolean doubleClick;
    private KeyEvent key;
    private CharacterEvent character;

    @Override
    public final boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        mouse = event;
        this.doubleClick = doubleClick;
        return mouseClicked(event.x(), event.y(), McKeys.button(event.button()));
    }

    public boolean mouseClicked(double x, double y, int button) {
        return super.mouseClicked(at(x, y), doubleClick);
    }

    @Override
    public final boolean mouseReleased(MouseButtonEvent event) {
        mouse = event;
        return mouseReleased(event.x(), event.y(), McKeys.button(event.button()));
    }

    public boolean mouseReleased(double x, double y, int button) {
        return super.mouseReleased(at(x, y));
    }

    @Override
    public final boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        mouse = event;
        return mouseDragged(event.x(), event.y(), McKeys.button(event.button()), dx, dy);
    }

    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return super.mouseDragged(at(x, y), dx, dy);
    }

    private MouseButtonEvent at(double x, double y) {
        return new MouseButtonEvent(x, y, mouse.buttonInfo());
    }

    @Override
    public final boolean keyPressed(KeyEvent event) {
        key = event;
        return keyPressed(McKeys.key(event), McKeys.scancode(event), McKeys.modifiers(event.modifiers()));
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return super.keyPressed(key);
    }

    @Override
    public final boolean keyReleased(KeyEvent event) {
        key = event;
        return keyReleased(McKeys.key(event), McKeys.scancode(event), McKeys.modifiers(event.modifiers()));
    }

    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return super.keyReleased(key);
    }

    @Override
    public final boolean charTyped(CharacterEvent event) {
        character = event;
        boolean taken = false;
        for (char c : Character.toChars(event.codepoint())) taken |= charTyped(c, 0);
        return taken;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        return super.charTyped(character);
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
