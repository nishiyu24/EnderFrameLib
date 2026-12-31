package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.MutationObserver;
import io.github.bulixengine.web.MutationObserverInit;
import io.github.bulixengine.web.MutationRecord;
import io.github.bulixengine.web.NodeList;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * 1 つのページの要素の数を、上限で止める（EF4-5。論理の側）。チャットの記録のように足し続けて消さないページが、ヒープを使い切らないため。超えたら、今足された
 * 要素を後ろから外す。前からある要素には触らない。読み込んだときから上限より大きいページは、その大きさまで。
 *
 * <p>全体を数えるのは 10 万個で約 25 ms 掛かるので、出入りした分だけを足し引きし、出入りが溜まったら数え直す。</p>
 */
final class PageElements {
    /** 1 つのページの要素の数の上限（文字の短い行で、約 130 MB）。 */
    static final int LIMIT = 100_000;

    private final String page;
    private final int limit;
    private final Runnable swapped;
    private @Nullable Document doc;
    private @Nullable MutationObserver observer;
    private volatile int count;
    private volatile boolean full;
    /** このページに許す数と、前に数え直してから出入りした数。 */
    private int allowed, moved;

    /**
     * @param page    ログに書くページの名前
     * @param swapped 要素が外れたか、画像が替わったとき
     */
    PageElements(String page, int limit, Runnable swapped) {
        this.page = page;
        this.limit = limit;
        this.swapped = swapped;
    }

    void attach(Document next) {
        if (observer != null) observer.disconnect();
        doc = next;
        observer = next.getDefaultView().newMutationObserver((records, o) -> changed(records));
        observer.observe(next, MutationObserverInit.builder().childList(true).subtree(true).attributes(true).attributeFilter("src").build());
        loaded();
    }

    /** ページの本文を入れた後: ここまでの要素は、そのまま認める。 */
    void loaded() {
        if (observer != null) observer.takeRecords();
        allowed = Math.max(limit, recount());
        full = false;
        swapped.run();
    }

    /** 全体を数え直す。 */
    int recount() {
        moved = 0;
        return count = doc == null ? 0 : doc.querySelectorAll("*").getLength();
    }

    /** 要素の数（どのスレッドからでもよい。前に数え直してからの出入りの分は、少しずれうる）。 */
    int count() { return count; }

    /** 上限を超えて、足された要素を外したか（どのスレッドからでもよい）。 */
    boolean full() { return full; }

    private void changed(List<MutationRecord> records) {
        List<Element> added = new ArrayList<>();
        int in = 0, out = 0;
        boolean left = false;
        for (MutationRecord r : records) {
            left |= "attributes".equals(r.getType());
            for (Element el : elements(r.getRemovedNodes())) {
                out += size(el);
                left = true;
            }
            for (Element el : elements(r.getAddedNodes())) {
                in += size(el);
                added.add(el);
            }
        }
        if (left) swapped.run();
        count += in - out;
        moved += in + out;
        if (moved > (count > allowed ? limit / 100 : limit / 10)) recount();
        if (count > allowed && !added.isEmpty()) cut(added, count - allowed);
    }

    /** {@code added} の後ろから {@code over} 個を外す。文書の順で後ろの要素は、中身も後ろにあるので、外した分だけ減る。数は、外した知らせが届いてから引く。 */
    private void cut(List<Element> added, int over) {
        for (int i = added.size() - 1; i >= 0 && over > 0; i--) {
            Element root = added.get(i);
            if (!root.isConnected()) continue;
            NodeList inside = root.querySelectorAll("*");
            int n = 1 + inside.getLength();
            if (n <= over) root.remove();
            else for (int k = n - 1 - over; k < n - 1; k++) if (inside.item(k) instanceof Element el && el.isConnected()) el.remove();
            over -= n;
        }
        if (full) return;
        full = true;
        EnderFrameLib.LOGGER.warn("[EnderFrameLib] page '{}' has {} elements, the most one page can have. New elements are removed; remove old ones to make room", page, allowed);
    }

    private static int size(Element el) { return 1 + el.querySelectorAll("*").getLength(); }

    private static List<Element> elements(NodeList nodes) {
        List<Element> out = new ArrayList<>();
        for (int i = 0, n = nodes.getLength(); i < n; i++) if (nodes.item(i) instanceof Element el) out.add(el);
        return out;
    }
}
