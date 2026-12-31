package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageNode;
import io.github.bulixengine.host.ElementHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** このフレームで窓に描いた頁（画面と HUD）の場所と、その上に重ねる印: 要素の枠と、間違いの数。Minecraft のスレッドだけ。 */
final class PageMarks {
    /** 描いた頁 1 つ。 */
    record Drawn(SessionContext session, double x, double y, float scale) {
        boolean over(double atX, double atY) { return atX >= x && atY >= y && atX < x + session.width() * scale && atY < y + session.height() * scale; }
    }

    /** 頁の中の要素。 */
    record Spot(SessionContext session, ElementHandle at) {}

    static final int CHOSEN = 0xFF35C9A5, POINTED = 0xFF6CC7FF;

    private final List<Drawn> drawn = new ArrayList<>();
    /** このフレームの頁を、まだ描いていない。26 では、この間にも押したことが届くので、描き始めるまでは前のフレームの場所で答える。 */
    private boolean starting;

    /** フレームの始まり。 */
    void clear() { starting = true; }

    void drawn(SessionContext session, double x, double y, float scale) {
        settle();
        drawn.add(new Drawn(session, x, y, scale));
    }

    /** このフレームで描いた分だけにする（頁を描く前と、全ての頁を描き終えた後）。 */
    void settle() {
        if (starting) drawn.clear();
        starting = false;
    }

    /** 一番手前の頁（無ければ null）。 */
    @Nullable SessionContext front() { return drawn.isEmpty() ? null : drawn.getLast().session; }

    boolean shows(SessionContext session) { return find(session) != null; }

    private @Nullable Drawn find(SessionContext session) {
        for (Drawn each : drawn) if (each.session == session) return each;
        return null;
    }

    /** 点（GUI の単位）にある、一番手前の頁の要素。 */
    @Nullable Spot at(double x, double y) {
        for (Drawn each : drawn.reversed()) {
            if (!each.over(x, y)) continue;
            var hit = each.session.input().hitAt((x - each.x) / each.scale, (y - each.y) / each.scale);
            if (hit.isPresent()) return new Spot(each.session, hit.get().element());
        }
        return null;
    }

    /** 要素の枠と、名前と大きさの札。描いていない頁（世界の頁）の要素は、何も出さない。 */
    void frame(GuiGraphics graphics, Font font, @Nullable Spot spot, int color, boolean named) {
        Drawn page = spot == null ? null : find(spot.session);
        var box = page == null ? null : spot.session.shownFrame().flatMap(f -> f.bounds(spot.at)).orElse(null);
        if (box == null) return;
        int x = (int) Math.round(page.x + box.getX() * page.scale), y = (int) Math.round(page.y + box.getY() * page.scale);
        int w = Math.max(1, (int) Math.round(box.getWidth() * page.scale)), h = Math.max(1, (int) Math.round(box.getHeight() * page.scale));
        graphics.fill(x, y, x + w, y + h, color & 0xFFFFFF | 0x33000000);
        graphics.renderOutline(x, y, w, h, color);
        PageNode node = named ? new OpenPage(spot.session).lately(spot.at) : null;
        if (node == null) return;
        String text = font.plainSubstrByWidth(node.selector(), 180) + "  " + Math.round(box.getWidth()) + " × " + Math.round(box.getHeight());
        int wide = font.width(text) + 6;
        int left = Math.clamp(x, 0, Math.max(0, graphics.guiWidth() - wide)), top = y >= 13 ? y - 13 : Math.min(y + h + 1, graphics.guiHeight() - 12);
        graphics.fill(left, top, left + wide, top + 12, 0xF014181D);
        graphics.drawString(font, text, left + 3, top + 2, color, false);
    }

    /** 間違いのある頁の左下に、その数。 */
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
