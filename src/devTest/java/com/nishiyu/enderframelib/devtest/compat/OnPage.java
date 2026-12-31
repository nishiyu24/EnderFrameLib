package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;

import com.nishiyu.enderframelib.devtools.game.OsInput;
import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import org.jetbrains.annotations.Nullable;

/** 開いている画面のページの、要素を読み、指して押し、打つ。 */
final class OnPage {
    private static final Minecraft MC = Minecraft.getInstance();

    private OnPage() {}

    /** ページのスレッドで {@code logic} を読む（ページが無い・5 秒かかった・失敗したなら {@code none}）。 */
    static <T> T read(Function<SessionContext, T> logic, T none) { return read(page(), logic, none); }

    /** 開いている画面のページ（ページの画面でなければ null）。 */
    private static @Nullable EnderScreen page() { return on(() -> Optional.ofNullable(MC.screen instanceof EnderScreen e ? e : null)).orElse(null); }

    /** {@code page}（画面か、画面に置いた部品）のページで読む。 */
    static <T> T read(@Nullable EnderScreen page, Function<SessionContext, T> logic, T none) {
        SessionContext s = page == null ? null : on(() -> Optional.ofNullable(ClientWebManager.getSession(page.getWebSessionId()))).orElse(null);
        if (s == null) return none;
        CompletableFuture<T> out = new CompletableFuture<>();
        s.post(() -> {
            try {
                out.complete(logic.apply(s));
            } catch (RuntimeException e) {
                out.complete(none);
            }
        });
        return out.completeOnTimeout(none, 5, TimeUnit.SECONDS).join();
    }

    static String text(String selector) { return text(page(), selector); }

    static String text(@Nullable EnderScreen page, String selector) { return read(page, s -> s.dom().querySelector(selector).getTextContent().strip(), ""); }

    /** 要素の真ん中（GUI の座標。無ければ null）。 */
    static double @Nullable [] at(String selector) { return at(page(), selector); }

    static double @Nullable [] at(@Nullable EnderScreen page, String selector) {
        DOMRect r = read(page, s -> {
            Element el = s.dom().querySelector(selector);
            return el == null || el.getBoundingClientRect().getWidth() <= 0 ? null : el.getBoundingClientRect();
        }, null);
        if (r == null) return null;
        Rect2i on = page.toScreenRect((int) r.getX(), (int) r.getY(), (int) r.getWidth(), (int) r.getHeight());
        return new double[] {on.getX() + on.getWidth() / 2.0, on.getY() + on.getHeight() / 2.0};
    }

    static void move(double[] gui) {
        doing(() -> OsInput.move(gui[0], gui[1]));
        frames(2);
    }

    static void click(double[] gui) { click(gui, InputConstants.MOUSE_BUTTON_LEFT, false); }

    static void click(double[] gui, int button, boolean shift) {
        move(gui);
        doing(() -> OsInput.mouse(button, true, shift));
        frames(2);
        doing(() -> OsInput.mouse(button, false, shift));
        frames(3);
    }

    /** 英小文字と数字を打つ（キーの番号は、その版の Minecraft の名前から引く）。 */
    static void type(String text) {
        for (char c : text.toCharArray()) type(InputConstants.getKey("key.keyboard." + c).getValue(), c);
    }

    /** 1 つの字を打つ（OS はキーの後に字を送る）。 */
    static void type(int key, char c) {
        press(key, c);
        frames(2);
    }

    /** キーを押して離す（{@code c} は、そのキーが打つ字。0 なら無い）。 */
    static void press(int key, char c) {
        doing(() -> {
            OsInput.key(key, InputConstants.PRESS);
            if (c != 0) OsInput.typed(c);
            OsInput.key(key, InputConstants.RELEASE);
        });
    }
}
