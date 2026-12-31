package com.nishiyu.enderframelib.devtools.ai;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.devtools.page.OnGame;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageClock;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.jetbrains.annotations.Nullable;

/** ツールが使うページ: AI が開いたものと、ゲームにもう出ているもの。ツールを動かすスレッドで使う（一度に 1 つ）。 */
final class AiPages {
    /** AI が開いておけるページの数。 */
    static final int MOST = 8;
    /** AI が開いたページの ID の始まり（続けて、開いたときの名前）。 */
    private static final String OWN = "ai/";

    /** AI が開いたページ。 */
    static final class Opened {
        final String name;
        final OwnPage page;
        /** プレイヤーの画面に出しているか。 */
        final boolean shown;
        /** ページが送った動作のうち、まだ知らせていないもの。 */
        final ConcurrentLinkedQueue<OwnPage.Action> sent = new ConcurrentLinkedQueue<>();
        volatile SessionContext session;
        volatile PageClock clock;

        Opened(String id, String name, boolean shown, AiShots shots) {
            this.name = name;
            this.shown = shown;
            page = new OwnPage(id);
            page.takeServerActions();
            page.listener(new OwnPage.Listener() {
                @Override public void action(OwnPage.Action action) { if (sent.size() < 100) sent.add(action); }

                @Override public void gone() {}

                @Override
                public void beforeNewFiles() {
                    if (session != null && clock != null) shots.beforeNewFiles(id, session, hands());
                }
            });
        }

        PageHands hands() { return new PageHands(session, clock, true); }
    }

    /**
     * ツールの相手 1 つ。
     *
     * @param opened AI が開いたページなら、それ
     */
    record Target(String id, SessionContext session, PageHands hands, @Nullable Opened opened) {
        OpenPage page() { return new OpenPage(session); }
    }

    private final Map<String, Opened> opened = new TreeMap<>();
    private final AiShots shots;

    AiPages(AiShots shots) { this.shots = shots; }

    /** ページ {@code name} を開く。同じ名前で開いたページがあれば、閉じて初めから。 */
    Target open(String name, int width, int height, Map<String, Object> values, Map<String, String> variables, boolean show) {
        String id = OWN + name;
        close(id);
        if (opened.size() >= MOST) throw new PageHands.Missed("You have " + MOST + " pages open. Close one first: " + String.join(", ", opened.keySet()));
        Opened made = new Opened(id, name, show, shots);
        opened.put(id, made);
        OnGame.run(() -> {
            ClientTemplateManager.clearCache(); // 閉じている間に直されたファイル
            made.page.show(name, "", width, height);
            values.forEach(made.page::set);
            if (show) made.page.openScreen();
            made.session = show ? made.page.session() : made.page.openUnseen(PageSize.of(width, height, 1));
        });
        made.clock = show ? new PageClock.Live(made.session) : new PageClock.Steered(made.session, variables);
        Target target = target(id, made);
        target.hands.settle();
        if (made.session.missingTemplate() == null) return target;
        close(id);
        throw new PageHands.Missed("There is no page " + name + ". The file is assets/<mod>/enderframe_ui/<name>.html, and the name is <mod>:<name>.");
    }

    /** ページの大きさを変える。画面に出しているページの大きさは、開くときに決まるので、同じ値で開き直す。 */
    Target resize(Target page, int width, int height) {
        Opened old = page.opened;
        if (old.shown) return open(old.name, width, height, OnGame.call(old.page::values), Map.of(), true);
        OnGame.run(() -> old.session.resize(width, height, 1));
        return page;
    }

    /** AI が開いたページを閉じる。無ければ false。 */
    boolean close(String id) {
        Opened gone = opened.remove(id);
        if (gone != null) OnGame.run(gone.page::close);
        return gone != null;
    }

    void closeAll() { for (String id : List.copyOf(opened.keySet())) close(id); }

    /** AI が開いて、まだあるページ。 */
    Map<String, Opened> opened() {
        opened.values().removeIf(o -> ClientWebManager.getSession(o.session.sessionId()) != o.session); // プレイヤーが画面を閉じた
        return opened;
    }

    /** ID が {@code id} のページ（AI が開いたページは、開いたときの名前でもよい）。null なら、開いているページが 1 つのときだけ、それ。 */
    Target find(@Nullable String id) {
        Map<String, Opened> mine = opened();
        List<String> all = new ArrayList<>(mine.keySet());
        for (OpenPage page : OpenPage.all()) if (!mine.containsKey(page.session().sessionId())) all.add(page.session().sessionId());
        if (id == null) {
            if (all.isEmpty()) throw new PageHands.Missed("No page is open. Use \"open\" with the name of a page.");
            if (all.size() > 1) throw new PageHands.Missed("Say which \"page\": " + String.join(", ", all));
            id = all.getFirst();
        }
        if (!all.contains(id) && mine.containsKey(OWN + id)) id = OWN + id;
        if (!all.contains(id)) throw new PageHands.Missed("No open page has the id " + id + ". Open pages: " + (all.isEmpty() ? "none" : String.join(", ", all)));
        if (mine.containsKey(id)) return target(id, mine.get(id));
        SessionContext session = ClientWebManager.getSession(id);
        if (session == null) throw new PageHands.Missed("The page " + id + " was just closed.");
        return new Target(id, session, new PageHands(session, new PageClock.Live(session), true), null);
    }

    /** AI が開いたページだけ。 */
    Target mine(@Nullable String id) {
        Target found = id == null && opened().size() == 1 ? find(opened.keySet().iterator().next()) : find(id);
        if (found.opened == null) throw new PageHands.Missed("You did not open the page " + found.id + ", so you can use it but not close or change it. \"open\" your own copy.");
        return found;
    }

    private static Target target(String id, Opened made) { return new Target(id, made.session, made.hands(), made); }
}
