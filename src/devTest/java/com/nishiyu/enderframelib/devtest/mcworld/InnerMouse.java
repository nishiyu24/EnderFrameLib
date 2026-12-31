package com.nishiyu.enderframelib.devtest.mcworld;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;

/**
 * 中のワールドのマウス（{@code Minecraft#mouseHandler} と入れ替える）。本物の画面は開閉のたびに捕捉を頼むが、OS のカーソルは外の画面の物なので、
 * 頼まれたことだけを覚える。位置は中の窓の GUI の座標で受け取る。
 */
final class InnerMouse extends MouseHandler {
    private final Minecraft mc;
    double x, y;
    /** 画面が開閉した（見た後に下ろす）。 */
    boolean turned;

    InnerMouse(Minecraft mc) {
        super(mc);
        this.mc = mc;
    }

    /** 読む側は「画面の幅 ÷ GUI の幅」で割って GUI の座標に直すので、その逆を返す。 */
    @Override public double xpos() { return x * mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth(); }

    @Override public double ypos() { return y * mc.getWindow().getScreenHeight() / mc.getWindow().getGuiScaledHeight(); }

    @Override public boolean isMouseGrabbed() { return mc.screen == null; }

    /** 画面が閉じた。押したままのボタンで、すぐ次の攻撃をしない（本物も同じ）。 */
    @Override
    public void grabMouse() {
        turned = true;
        ClientParts.set(ClientParts.MISS, mc, 10000);
    }

    @Override public void releaseMouse() { turned = true; }
}
