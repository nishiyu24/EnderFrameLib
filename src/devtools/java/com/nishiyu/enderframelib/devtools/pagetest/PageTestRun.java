package com.nishiyu.enderframelib.devtools.pagetest;

import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.devtools.page.OnGame;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageClock;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.devtools.page.Picture;
import com.nishiyu.enderframelib.devtools.page.ProblemLines;
import com.nishiyu.enderframelib.resource.PageProblem;
import com.nishiyu.enderframelib.resource.ProblemKind;
import io.github.bulixengine.host.MouseButton;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/** 試験 1 つを動かす（裏のスレッド）。頁は画面に出さず、時刻も自分で進めるので、遊んでいる画面にも、PC の速さにも左右されない。 */
final class PageTestRun {
    /** {@code wait} で要素を待つ上限（頁の時刻のミリ秒）。 */
    private static final double MOST_WAIT_MS = 10_000;

    private final PageTest test;
    /** 撮った絵を受ける口（名前と絵）。 */
    private final BiConsumer<String, Picture> shots;
    /** 頁が送った動作のうち、まだ {@code sent} で確かめていないもの。 */
    private final List<OwnPage.Action> sent = new CopyOnWriteArrayList<>();

    PageTestRun(PageTest test, BiConsumer<String, Picture> shots) {
        this.test = test;
        this.shots = shots;
    }

    /** 手順を順に行う。途中でできないことがあれば {@link PageHands.Missed}（文は、何番目の手順かから始まる）。 */
    void run() {
        OwnPage page = new OwnPage("enderframelib_devtools:test/" + test.name());
        page.listener(new OwnPage.Listener() {
            @Override public void action(OwnPage.Action action) { sent.add(action); }

            @Override public void gone() {}
        });
        try {
            SessionContext session = OnGame.call(() -> {
                page.show(test.page(), "", test.width(), test.height());
                test.values().forEach(page::set);
                return page.openUnseen(PageSize.of(test.width(), test.height(), test.scale()));
            });
            PageHands hands = new PageHands(session, new PageClock.Steered(session, test.variables()));
            hands.settle();
            if (session.missingTemplate() != null) throw new PageHands.Missed("no such page: " + test.page());
            int at = 0;
            for (PageTest.Step step : test.steps()) {
                at++;
                try {
                    act(step, page, hands);
                } catch (PageHands.Missed e) {
                    throw new PageHands.Missed("step " + at + ": " + e.getMessage());
                }
            }
            OpenPage opened = new OpenPage(session);
            List<PageProblem> wrong = OnGame.await(opened.check()).with(opened.happened()).stream().filter(p -> p.kind() != ProblemKind.CSS).toList(); // 読めない CSS は、わざと書くこともある
            if (!wrong.isEmpty()) throw new PageHands.Missed("the page has problems: " + String.join(" / ", wrong.stream().map(ProblemLines::plain).toList()));
        } finally {
            OnGame.run(page::close);
        }
    }

    private void act(PageTest.Step step, OwnPage page, PageHands hands) {
        switch (step) {
            case PageTest.Step.Click s -> hands.click(s.on(), s.right() ? MouseButton.RIGHT : MouseButton.LEFT);
            case PageTest.Step.Hover s -> hands.hover(s.on());
            case PageTest.Step.Type s -> {
                if (s.into() != null) hands.click(s.into());
                hands.type(s.text());
            }
            case PageTest.Step.Key s -> hands.key(s.key());
            case PageTest.Step.Scroll s -> hands.scroll(s.on(), s.by());
            case PageTest.Step.Wheel s -> hands.wheel(s.on(), s.by());
            case PageTest.Step.Wait s -> hands.clock().pass(s.ms());
            case PageTest.Step.WaitFor s -> {
                for (double end = hands.clock().now() + MOST_WAIT_MS; !hands.has(s.selector()); hands.clock().frame()) {
                    if (hands.clock().now() > end) throw new PageHands.Missed("no element matched " + s.selector() + " for " + Math.round(MOST_WAIT_MS / 1000) + " seconds");
                }
            }
            case PageTest.Step.Set s -> {
                OnGame.run(() -> s.values().forEach(page::set));
                hands.clock().frame();
            }
            case PageTest.Step.Expect s -> {
                hands.settle();
                String text = hands.text(s.on());
                if (!text.equals(s.text())) throw new PageHands.Missed(s.on() + " says \"" + text + "\", not \"" + s.text() + "\"");
            }
            case PageTest.Step.Sent s -> {
                hands.settle();
                OwnPage.Action found = sent.stream().filter(a -> a.name().equals(s.action()) && (s.value() == null || s.value().equals(a.value()))).findFirst()
                        .orElseThrow(() -> new PageHands.Missed("the page did not send " + s.action() + (s.value() == null ? "" : " with \"" + s.value() + "\"") + "; it sent " + sent.stream().map(a -> a.name() + ":" + a.value()).toList()));
                sent.remove(found);
            }
            case PageTest.Step.Shot s -> {
                hands.settle();
                shots.accept(s.name(), hands.picture(test.scale()));
            }
        }
    }
}
