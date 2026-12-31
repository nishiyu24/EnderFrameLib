package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.MutationObserver;
import io.github.bulixengine.web.MutationObserverInit;
import org.jetbrains.annotations.Nullable;

/**
 * ページの要素・属性・文字が変わったかを見る（EF13-12）。木を出している間だけ見て、見終わったら {@link #close} する。ページが変わらない間は、何の仕事も無い。
 */
public final class PageChanges implements AutoCloseable {
    private static final MutationObserverInit ALL = MutationObserverInit.builder().childList(true).subtree(true).attributes(true).characterData(true).build();

    private final SessionContext session;
    private volatile boolean changed;
    private boolean closed;
    private int version = -1;
    /** 見ている文書（論理の側）。 */
    private @Nullable Document document;
    private @Nullable MutationObserver observer;

    public PageChanges(SessionContext session) { this.session = session; }

    /** 前に聞いてから変わったか（初めてなら true）。1 つのスレッドから聞く。 */
    public boolean take() {
        int now = session.documentVersion();
        if (now != version) {
            version = now;
            changed = false; // 見始めた後の変化を消さないように、頼む前に
            session.post(this::follow);
            return true;
        }
        if (!changed) return false;
        changed = false;
        return true;
    }

    private void follow() {
        if (closed || session.dom() == document) return;
        if (observer != null) observer.disconnect();
        document = session.dom();
        observer = document.getDefaultView().newMutationObserver((records, self) -> changed = true);
        observer.observe(document, ALL);
        changed = true; // 前の答えを作ってから見始めるまでの間の分
    }

    @Override
    public void close() {
        session.post(() -> {
            closed = true;
            if (observer != null) observer.disconnect();
            observer = null;
            document = null;
        });
    }
}
