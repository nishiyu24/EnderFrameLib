package com.nishiyu.enderframelib.mc.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** 画面の部品を、1.21.1 の形のメソッドで書けるようにする（{@link McScreen} と同じ）。 */
public abstract class McWidget extends AbstractWidget {
    protected McWidget(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Override
    protected final void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        renderWidget(graphics, mouseX, mouseY, partialTick);
        typing.frame();
    }

    protected abstract void renderWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick);

    // ------------------------------------------------------------------ 入力: 26 の知らせを、1.21.1 の形のメソッドへ渡す

    @Override
    public final boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return mouseClicked(event.x(), event.y(), McKeys.button(event.button()));
    }

    public abstract boolean mouseClicked(double x, double y, int button);

    @Override
    public final boolean mouseReleased(MouseButtonEvent event) {
        return mouseReleased(event.x(), event.y(), McKeys.button(event.button()));
    }

    public abstract boolean mouseReleased(double x, double y, int button);

    @Override
    public final boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return mouseDragged(event.x(), event.y(), McKeys.button(event.button()), dx, dy);
    }

    public abstract boolean mouseDragged(double x, double y, int button, double dx, double dy);

    @Override
    public final boolean keyPressed(KeyEvent event) {
        return keyPressed(McKeys.key(event), McKeys.scancode(event), McKeys.modifiers(event.modifiers()));
    }

    public abstract boolean keyPressed(int keyCode, int scanCode, int modifiers);

    @Override
    public final boolean keyReleased(KeyEvent event) {
        return keyReleased(McKeys.key(event), McKeys.scancode(event), McKeys.modifiers(event.modifiers()));
    }

    public abstract boolean keyReleased(int keyCode, int scanCode, int modifiers);

    @Override
    public final boolean charTyped(CharacterEvent event) {
        boolean taken = false;
        for (char c : Character.toChars(event.codepoint())) taken |= charTyped(c, 0);
        return taken;
    }

    public abstract boolean charTyped(char codePoint, int modifiers);

    // ------------------------------------------------------------------ 文字の欄

    private final McTyping typing = new McTyping(this);

    @Override
    public boolean preeditUpdated(@Nullable PreeditEvent event) {
        return typing.composing(event);
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused) typing.end(); // 次の部品が欄なら、その欄が知らせる前に取り消す
    }
}
