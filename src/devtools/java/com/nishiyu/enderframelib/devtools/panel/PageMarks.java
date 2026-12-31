package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtools.game.GamePart;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageBox;
import com.nishiyu.enderframelib.devtools.page.PageNode;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.inspect.BoxEdges;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** このフレームで窓に描いたページ（画面と HUD）の場所と、その上に重ねる印: 要素の枠と、エラーの数。Minecraft のスレッドだけ。 */
final class PageMarks {
    /** 描いたページ 1 つ。 */
    record Drawn(SessionContext session, double x, double y, float scale) {
        boolean over(double atX, double atY) { return atX >= x && atY >= y && atX < x + session.width() * scale && atY < y + session.height() * scale; }
    }

    /** 枠を付けて示す物。 */
    sealed interface Spot {}

    /** ページの中の要素。 */
    record OnPage(SessionContext session, ElementHandle at) implements Spot {}

    /** ゲームの画面の部品。 */
    record OnScreen(GamePart part) implements Spot {}

    static final int CHOSEN = 0xFF35C9A5, POINTED = 0xFF6CC7FF;
    /** 指している要素の、余白・枠・内側・中身の色（「ボックス」の図と同じ色）。 */
    private static final int MARGIN = 0x99E8B27A, BORDER = 0x99F1D694, PADDING = 0x99A9D59B, CONTENT = 0x778EC3E6;

    private final List<Drawn> drawn = new ArrayList<>();
    /** このフレームのページを、まだ描いていない。26 では、この間にも押したことが届くので、描き始めるまでは前のフレームの場所で答える。 */
    private boolean starting;

    /** フレームの始まり。 */
    void clear() { starting = true; }

    void drawn(SessionContext session, double x, double y, float scale) {
        settle();
        drawn.add(new Drawn(session, x, y, scale));
    }

    /** このフレームで描いた分だけにする（ページを描く前と、全てのページを描き終えた後）。 */
    void settle() {
        if (starting) drawn.clear();
        starting = false;
    }

    /** 一番手前のページ（無ければ null）。 */
    @Nullable SessionContext front() { return drawn.isEmpty() ? null : drawn.getLast().session; }

    boolean shows(SessionContext session) { return find(session) != null; }

    private @Nullable Drawn find(SessionContext session) {
        for (Drawn each : drawn) if (each.session == session) return each;
        return null;
    }

    /** 点（GUI の単位）にある、一番手前のページの要素。 */
    @Nullable OnPage at(double x, double y) {
        for (Drawn each : drawn.reversed()) {
            if (!each.over(x, y)) continue;
            var hit = each.session.input().hitAt((x - each.x) / each.scale, (y - each.y) / each.scale);
            if (hit.isPresent()) return new OnPage(each.session, hit.get().element());
        }
        return null;
    }

    /** 指している要素の、余白・枠・内側・中身を塗り分ける。塗れたら true。 */
    boolean parts(GuiGraphics graphics, @Nullable Spot spot) {
        if (!(spot instanceof OnPage at) || find(at.session) == null) return false;
        Drawn page = find(at.session);
        var box = at.session.shownFrame().flatMap(f -> f.bounds(at.at)).orElse(null);
        PageBox parts = box == null ? null : new OpenPage(at.session).latelyBox(at.at);
        if (parts == null) return false;
        double[] edge = {page.x + box.getX() * page.scale, page.y + box.getY() * page.scale, page.x + (box.getX() + box.getWidth()) * page.scale, page.y + (box.getY() + box.getHeight()) * page.scale};
        BoxEdges margin = parts.margin();
        double[] outer = inside(edge, new BoxEdges(Math.min(0, -margin.top()), Math.min(0, -margin.right()), Math.min(0, -margin.bottom()), Math.min(0, -margin.left())), page.scale);
        double[] padding = inside(edge, parts.border(), page.scale), content = inside(padding, parts.padding(), page.scale);
        ring(graphics, outer, edge, MARGIN);
        ring(graphics, edge, padding, BORDER);
        ring(graphics, padding, content, PADDING);
        fill(graphics, content[0], content[1], content[2], content[3], CONTENT);
        return true;
    }

    /** 四角（左・上・右・下）を、{@code by} だけ狭める。 */
    private static double[] inside(double[] box, BoxEdges by, double scale) {
        return new double[] {box[0] + by.left() * scale, box[1] + by.top() * scale, box[2] - by.right() * scale, box[3] - by.bottom() * scale};
    }

    /** {@code outer} の中の、{@code inner} の外。 */
    private static void ring(GuiGraphics graphics, double[] outer, double[] inner, int color) {
        fill(graphics, outer[0], outer[1], outer[2], inner[1], color);
        fill(graphics, outer[0], inner[3], outer[2], outer[3], color);
        fill(graphics, outer[0], inner[1], inner[0], inner[3], color);
        fill(graphics, inner[2], inner[1], outer[2], inner[3], color);
    }

    private static void fill(GuiGraphics graphics, double left, double top, double right, double bottom, int color) {
        int x = (int) Math.round(left), y = (int) Math.round(top), toX = (int) Math.round(right), toY = (int) Math.round(bottom);
        if (toX > x && toY > y) graphics.fill(x, y, toX, toY, color);
    }

    /** 枠と、名前と大きさのラベル。描いていないページ（ワールドのページ）の要素と、場所の無い部品は、何も出さない。 */
    void frame(GuiGraphics graphics, Font font, @Nullable Spot spot, int color, boolean named, boolean filled) {
        switch (spot) {
            case OnPage at -> {
                Drawn page = find(at.session);
                var box = page == null ? null : at.session.shownFrame().flatMap(f -> f.bounds(at.at)).orElse(null);
                if (box == null) return;
                PageNode node = named ? new OpenPage(at.session).lately(at.at) : null;
                frame(graphics, font, page.x + box.getX() * page.scale, page.y + box.getY() * page.scale, box.getWidth() * page.scale, box.getHeight() * page.scale, color,
                        node == null ? null : node.selector(), Math.round(box.getWidth()) + " × " + Math.round(box.getHeight()), filled);
            }
            case OnScreen at -> {
                GamePart.Spot box = at.part.spot().get();
                if (box != null) frame(graphics, font, box.x(), box.y(), box.width(), box.height(), color, named ? at.part.type() : null, Math.round(box.width()) + " × " + Math.round(box.height()), filled);
            }
            case null -> {}
        }
    }

    private static void frame(GuiGraphics graphics, Font font, double atX, double atY, double width, double height, int color, @Nullable String name, String size, boolean filled) {
        int x = (int) Math.round(atX), y = (int) Math.round(atY), w = Math.max(1, (int) Math.round(width)), h = Math.max(1, (int) Math.round(height));
        if (filled) graphics.fill(x, y, x + w, y + h, color & 0xFFFFFF | 0x33000000);
        graphics.renderOutline(x, y, w, h, color);
        if (name == null) return;
        String text = font.plainSubstrByWidth(name, 180) + "  " + size;
        int wide = font.width(text) + 6;
        int left = Math.clamp(x, 0, Math.max(0, graphics.guiWidth() - wide)), top = y >= 13 ? y - 13 : Math.min(y + h + 1, graphics.guiHeight() - 12);
        graphics.fill(left, top, left + wide, top + 12, 0xF014181D);
        graphics.drawString(font, text, left + 3, top + 2, color, false);
    }

    /** エラーのあるページの左下に、その数。 */
    void problems(GuiGraphics graphics, Font font, ToIntFunction<SessionContext> known, Component key) {
        for (Drawn each : drawn) {
            int found = known.applyAsInt(each.session);
            if (found == 0) continue;
            Component text = Component.translatable("enderframelib_devtools.problem.count", found, key);
            int x = (int) Math.round(each.x), bottom = Math.min(graphics.guiHeight(), (int) Math.round(each.y + each.session.height() * each.scale));
            graphics.fill(x, bottom - 13, x + font.width(text) + 8, bottom, 0xEE3B1219);
            graphics.drawString(font, text, x + 4, bottom - 10, 0xFFFFFFFF, false);
        }
    }

    boolean any(ToIntFunction<SessionContext> known) {
        for (Drawn each : drawn) if (known.applyAsInt(each.session) > 0) return true;
        return false;
    }
}
