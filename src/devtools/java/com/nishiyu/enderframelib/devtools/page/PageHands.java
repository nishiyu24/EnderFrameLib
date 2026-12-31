package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.PagePicture;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.HitResult;
import io.github.bulixengine.host.HostInput;
import io.github.bulixengine.host.MouseButton;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLImageElement;
import java.util.List;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * ページ 1 枚を外から操作する（EF13-4）。ページの試験も AI のツールも、ここだけを通す。裏のスレッドから呼び、それぞれの操作は、ページがそれを済ませて 1 フレーム
 * 進んでから戻る。プレイヤーの手と同じ入力を送るので、見えない要素や、ほかの物の下にある要素は押せない（{@link Missed}）。
 */
public final class PageHands {
    /** 操作できなかった。文は、ページを作る人に見せる。 */
    public static final class Missed extends RuntimeException {
        public Missed(String why) { super(why); }
    }

    /** 動きが止まるのを待つ上限（ページの時刻のミリ秒）。ずっと動くページは、ここで進めるのをやめる。 */
    private static final int MOST_SETTLE_MS = 1000;
    /** 次のフレームまでがこれより長ければ、動きは止まっている（時計の針のように、たまに変わるだけ）。 */
    private static final double STILL_MS = 100;
    /** 画像が届くのを待つ上限（実際の時間）。 */
    private static final long MOST_IMAGES_MS = 10_000;

    /** ページの点（CSS px）。 */
    public record Spot(double x, double y) {}

    private final SessionContext session;
    private final PageClock clock;
    private final boolean still;

    public PageHands(SessionContext session, PageClock clock) { this(session, clock, false); }

    /** @param still 回り続ける 3D とエンティティを、待たずに、いつも初めの向きで撮るか */
    public PageHands(SessionContext session, PageClock clock, boolean still) {
        this.session = session;
        this.clock = clock;
        this.still = still;
    }

    public PageClock clock() { return clock; }

    /** ページの ID。 */
    public String page() { return session.sessionId(); }

    // ------------------------------------------------------------------ 押す

    public void hover(String selector) {
        Spot at = spot(selector);
        send(HostInput.pointerMove(at.x, at.y));
    }

    public Spot click(String selector) { return click(selector, MouseButton.LEFT); }

    /** @return 押した点 */
    public Spot click(String selector, MouseButton button) {
        hover(selector);
        Spot at = spot(selector); // 指したら動く要素もある
        HostInput to = HostInput.pointerMove(at.x, at.y), down = HostInput.pointerButton(button, true), up = HostInput.pointerButton(button, false);
        if (clock instanceof PageClock.Live) send(to, down, up); // 間を空けると、ゲームが本当のマウスの場所を送ってきて、離す所がずれる
        else {
            send(to, down);
            send(up);
        }
        return at;
    }

    /** ホイールを {@code notches} 目盛り回す（正なら下へ）。 */
    public void wheel(String selector, double notches) {
        Spot at = spot(selector);
        send(HostInput.pointerMove(at.x, at.y), HostInput.wheel(0, -notches));
    }

    /** 要素の中を、下へ {@code by} px 送る（負なら上へ）。 */
    public void scroll(String selector, double by) {
        ask(() -> {
            one(selector).scrollBy(0, by);
            return null;
        });
        clock.frame();
    }

    // ------------------------------------------------------------------ 打つ

    /** 今フォーカスのある欄に、文字を入れる。 */
    public void type(String text) { send(HostInput.text(text)); }

    public void key(PageKey key) {
        String typed = key.typed();
        HostInput down = HostInput.key(true, key.key(), key.code(), key.mods(), false), up = HostInput.key(false, key.key(), key.code(), key.mods(), false);
        if (typed.isEmpty()) send(down, up);
        else send(down, HostInput.text(typed), up);
    }

    /** 要素が出るまで進める。{@code mostMs} まで出なければ {@link Missed}。 */
    public void waitFor(String selector, double mostMs) {
        for (double end = clock.now() + mostMs; !has(selector); clock.frame()) if (clock.now() > end) throw new Missed("no element matched " + selector + " for " + Math.round(mostMs / 1000) + " seconds");
    }

    // ------------------------------------------------------------------ 見る

    /** 初めの要素。 */
    public ElementHandle at(String selector) { return ask(() -> session.view().elements().handle(one(selector))); }

    /** ページの点（CSS px）に見えている要素。 */
    public ElementHandle at(double x, double y) {
        return OnGame.call(() -> session.frame().committed().hitTest(x, y).map(HitResult::element)).orElseThrow(() -> new Missed("there is no element at " + x + ", " + y));
    }

    public boolean has(String selector) { return ask(() -> first(selector) != null); }

    /** 初めの要素の文字（前後と、続いた空白を詰めたもの）。 */
    public String text(String selector) { return ask(() -> one(selector).getTextContent().replaceAll("\\s+", " ").strip()); }

    /** 画像が揃い、動きが止まるまで進める（ずっと動くページは、1 秒ぶんで戻る）。 */
    public void settle() {
        for (long end = System.currentTimeMillis() + MOST_IMAGES_MS; !imagesHere() && System.currentTimeMillis() < end; ) {
            clock.receive();
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        clock.frame(); // 揃った画像の大きさで、組み直す
        for (double end = clock.now() + MOST_SETTLE_MS; (!still && session.moves() || clock.untilNext() <= STILL_MS) && clock.now() < end; ) clock.frame();
    }

    private boolean imagesHere() {
        return ask(() -> {
            for (var all = session.dom().querySelectorAll("img").iterator(); all.hasNext(); ) if (all.next() instanceof HTMLImageElement img && !img.isComplete()) return false;
            return true;
        });
    }

    /** 今のページを撮る。1 CSS px を {@code density} 画素にする。 */
    public Picture picture(float density) { return OnGame.call(() -> pictureNow(density)); }

    /** {@link #picture} の、Minecraft のスレッドで動いている中から呼ぶ形。 */
    public Picture pictureNow(float density) {
        PagePicture taken = PagePicture.take(session, clock.now(), density, still);
        return Picture.ofPremultiplied(taken.width(), taken.height(), taken.pixels());
    }

    // ------------------------------------------------------------------

    private void send(HostInput... inputs) {
        OnGame.run(() -> session.send(inputs));
        clock.frame();
    }

    private <T> T ask(Supplier<T> question) { return OnGame.await(session.ask(question)); }

    private @Nullable Element first(String selector) {
        try {
            return session.dom().querySelector(selector);
        } catch (RuntimeException e) {
            throw new Missed("not a selector: " + selector);
        }
    }

    private Element one(String selector) {
        Element found = first(selector);
        if (found == null) throw new Missed("no element matches " + selector);
        return found;
    }

    /** 要素を押せる所（真ん中）。ページの外か、送るボックスの外にあれば、先に送って見せる。押せなければ {@link Missed}。 */
    public Spot spot(String selector) {
        boolean outside = ask(() -> {
            Spot at = middle(selector, one(selector));
            return !(at.x >= 0 && at.y >= 0 && at.x < session.width() && at.y < session.height());
        });
        if (outside) bring(selector);
        clock.frame(); // 当たり判定は、描いた姿で決まる
        Spot at = ask(() -> middle(selector, one(selector)));
        String over = over(selector, at);
        if (!over.isEmpty() && !outside) {
            bring(selector); // 一覧のボックスの中で、見えない所へ送られているのかもしれない
            at = ask(() -> middle(selector, one(selector)));
            over = over(selector, at);
        }
        if (!over.isEmpty()) throw new Missed(selector + " cannot be reached: " + over + " is in front of it");
        return at;
    }

    /** つかむ要素と、行き先の要素を押せる所。同時に見える所まで送る。 */
    public Spot[] spots(String from, String to) {
        spot(from);
        spot(to); // それぞれは押せる。1 つずつの理由は、ここで答える
        for (String first : new String[] {null, from, to}) { // 送るのは、選んだ要素が箱の一番上に来る所まで
            if (first != null) bring(first);
            Spot at = seen(from), end = seen(to);
            if (at != null && end != null) return new Spot[] {at, end};
        }
        throw new Missed(from + " and " + to + " cannot be seen at the same time");
    }

    /** 今の姿のままで押せる所（送らない。押せなければ null）。 */
    private @Nullable Spot seen(String selector) {
        Spot at = ask(() -> middle(selector, one(selector)));
        return at.x >= 0 && at.y >= 0 && at.x < session.width() && at.y < session.height() && over(selector, at).isEmpty() ? at : null;
    }

    private void bring(String selector) {
        ask(() -> {
            one(selector).scrollIntoView();
            return null;
        });
        clock.frame();
    }

    /** 点 {@code at} で、要素の手前にある物（無ければ空）。 */
    private String over(String selector, Spot at) {
        ElementHandle hit = OnGame.call(() -> session.frame().committed().hitTest(at.x, at.y).map(HitResult::element).orElse(null));
        return ask(() -> {
            Element wanted = one(selector), top = hit == null ? null : session.view().elements().resolve(hit).orElse(null);
            if (top != null && (wanted.contains(top) || top.contains(wanted) && !top.equals(session.dom().getBody()) && inline(top))) return "";
            return top == null ? "nothing" : PageNode.of(session.view(), top, PageNode.Limits.ONE).selector();
        });
    }

    /** ラベルの中の文字など、受けるのが外側の要素になるもの。 */
    private static boolean inline(Element top) { return List.of("label", "button", "a").contains(top.getLocalName()); }

    private static Spot middle(String selector, Element el) {
        DOMRect r = el.getBoundingClientRect();
        if (r.getWidth() <= 0 || r.getHeight() <= 0) throw new Missed(selector + " is not shown");
        return new Spot(r.getX() + r.getWidth() / 2, r.getY() + r.getHeight() / 2);
    }
}
