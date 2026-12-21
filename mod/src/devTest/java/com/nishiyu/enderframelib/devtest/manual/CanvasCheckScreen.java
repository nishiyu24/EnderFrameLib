package com.nishiyu.enderframelib.devtest.manual;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.gui.AbstractEnderScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Canvas の見本の画面（M6f-7H-7。開発の起動だけ。{@code /efdevc canvas}）。「描く」で MOD の補助関数（{@code Canvas2DContext}）が
 * 頁の {@code <canvas id="board">} へ描き、「文書を替える」で canvas の無い文書（{@link #OTHER}）へ替え、「戻る」で {@link #PAGE} を
 * 読み直す。canvas の中身は要素のものなので、替えて戻ると空（白）に戻り、画面を閉じて開き直しても空から始まる。
 */
public class CanvasCheckScreen extends AbstractEnderScreen {
    public static final ResourceLocation PAGE = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "devtest/canvas_check.html");
    public static final ResourceLocation OTHER = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "devtest/canvas_other.html");
    public static final int WIDTH = 640;
    public static final int HEIGHT = 360;
    /** 描く canvas の id。 */
    static final String BOARD = "board";

    private int draws;

    public CanvasCheckScreen() {
        this("devtest_canvas");
    }

    /** セッションの名前を決めて開く（試験）。 */
    public CanvasCheckScreen(String sessionId) {
        super(Component.literal("Canvas check"), sessionId, WIDTH, HEIGHT);
        setHtmlResource(PAGE);
    }

    @Override
    protected void registerWebActions() {
        onAction("canvas:draw", this::drawSample);
        onAction("canvas:clear", () -> getCanvas(BOARD).clear());
        onAction("canvas:swap", () -> show(OTHER));
        onAction("canvas:back", () -> show(PAGE));
    }

    /** 補助関数で一通り描く（角丸の矩形・線・曲線・矢印・円・折れ線・文字）。押すたびに色を変える。 */
    void drawSample() {
        draws++;
        int accent = (draws % 2 == 1) ? 0xFF4A90D9 : 0xFFD9534F;
        getCanvas(BOARD).clear()
                .fillRoundedRect(10, 10, 140, 90, 12, accent)
                .drawLine(170, 20, 300, 90, 4, 0xFF2E7D32)
                .drawBezier(170, 120, 210, 40, 260, 200, 300, 120, 3, 0xFF6A1B9A)
                .drawArrow(320, 50, 460, 50, 3, 12, 0xFF000000)
                .drawCircle(380, 140, 40, 0, accent)
                .drawCircle(380, 140, 50, 3, 0xFF000000)
                .drawSparkline(new float[]{0.1f, 0.6f, 0.3f, 0.9f, 0.5f, 0.8f}, 10, 120, 140, 80, 2, 0xFFE65100, 0x40E65100)
                .drawText("Canvas 2D #" + draws, 10, 205, 0xFF000000, 1.0f);
        setElementText("count", "描いた回数: " + draws);
    }

    /** 文書を {@code page} に替える（canvas の中身は要素と一緒に消える）。 */
    void show(ResourceLocation page) {
        setHtmlResource(page);
        reloadWebUI(true);
    }
}
