package com.nishiyu.enderframelib.devtest.mcworld;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** モニターで遊んでいる間だけ開く、何も描かない画面。外の人に行くはずのキーとマウスを、全て中のワールドへ渡す。閉じると、中のワールドから出て、最後の景色だけが残る。 */
final class MonitorScreen extends Screen {
    final MonitorView view;
    /** 別の画面に替わった（自分で閉じると、替わった先を消してしまう）。 */
    boolean gone;

    private MonitorScreen(MonitorView view) {
        super(Component.empty());
        this.view = view;
    }

    /** {@code pos} を左下とするモニターで遊び始める。よいかどうかは、サーバーが決める。 */
    static void open(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (InnerClient.busy() || mc.level == null) return; // 中のワールドのモニターは、消えた画面
        Monitor m = Monitor.at(mc.level, pos);
        if (m != null) mc.setScreen(new MonitorScreen(MonitorView.start(m)));
    }

    @Override public void render(GuiGraphics g, int x, int y, float partialTick) { }

    @Override public boolean isPauseScreen() { return false; }

    // ------------------------------------------------------------------ キーとマウス

    @Nullable
    private Spot spot(double x, double y) { return view.under(x / width, y / height); }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        view.play.clicked(spot(x, y), button);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        view.play.released(spot(x, y), button);
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        Spot to = spot(x, y), from = spot(x - dx, y - dy);
        if (to != null && from != null) view.play.dragged(to, button, to.x() - from.x(), to.y() - from.y());
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        view.play.scrolled(spot(x, y), sx, sy);
        return true;
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        view.play.typed(c, modifiers);
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        view.play.keyUp(key, scan, modifiers);
        return true;
    }

    /** 中の画面が開いていれば、Esc はそれを閉じる。開いていなければ、遊ぶのをやめる。 */
    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (!view.play.keyDown(key, scan, modifiers)) onClose();
        return true;
    }

    // ------------------------------------------------------------------ 終わり

    @Override
    public void removed() {
        gone = true;
        view.rest();
    }
}
