package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import org.jetbrains.annotations.Nullable;

/** 画面の中で動く体と、それがいるワールド（Minecraft のスレッドだけ）。外のワールドのコピーを歩く {@link Walker} と、中のワールドの {@link InnerClient} がある。 */
interface Body {
    /** 押しているキー。 */
    record Keys(boolean up, boolean down, boolean left, boolean right, boolean jump, boolean sneak, boolean sprint, boolean attack, boolean use) {
        static final Keys NONE = new Keys(false, false, false, false, false, false, false);

        Keys(boolean up, boolean down, boolean left, boolean right, boolean jump, boolean sneak, boolean sprint) { this(up, down, left, right, jump, sneak, sprint, false, false); }
    }

    ClientLevel world();

    /** 今の体（中のワールドでは、復活すると替わる）。 */
    AbstractClientPlayer self();

    /** 1 刻み進める（20 Hz）。 */
    void step(Keys keys);

    /** 1 フレームに 1 度、目の位置を読む前に呼ぶ。 */
    default void frame(float partial) { }

    /** 押した瞬間（攻撃・設置・持ち物の枠など。{@link Keys} は押し続けている間）。 */
    default void press(InputConstants.Key key) { }

    /** ホイール（持つ枠を替える）。 */
    default void scroll(double by) { }

    /** 水の中の見通し（0〜1）。 */
    float waterVision();

    /** 光の表（16×16。横がブロックの光、縦が空の光）。まだ無ければ null。 */
    @Nullable
    NativeImage light();

    /** このワールドの目（エンティティや音の処理が「見ている所」として読む）。 */
    Camera camera();

    /** 描く処理 {@code task} を、このワールドの中で走らせる。{@code things} は、Minecraft の描く処理の頂点の受け手。 */
    default void draw(Things things, Runnable task) { task.run(); }

    /** このワールドが無くなった（{@link #world()} の替わりは来ない）。 */
    boolean gone();
}
