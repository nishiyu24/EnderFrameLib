package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.common.UiStateStore;
import com.nishiyu.enderframelib.core.dom.Bindings;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * リアクティブ状態のストア。実体はコアの {@link UiStateStore} で、ここは文書を持つセッションを
 * {@link ClientWebManager} の台帳から引く口と、下位互換用のヘルパー委譲だけを持つ。
 */
public class ReactiveStateStore extends UiStateStore {

    public ReactiveStateStore(String sessionId) {
        super(sessionId, () -> { SessionContext s = ClientWebManager.getSession(sessionId); return s != null ? s.view() : null; },
                task -> { // DOM へ写すのはセッションの論理のスレッド（M3f-9b）
                    SessionContext s = ClientWebManager.getSession(sessionId);
                    if (s != null) s.onLogic(task);
                });
    }

    // ------------------------------------------------------------------
    // 下位互換用ヘルパー委譲（Bindings へ委譲）
    // ------------------------------------------------------------------

    public static List<HtmlNode> extractTemplateChildren(HtmlNode src) {
        return Bindings.extractTemplateChildren(src);
    }

    public static Boolean evaluateCondition(String expr, Map<String, String> scopeData) {
        return Bindings.evaluateCondition(expr, scopeData);
    }

    public static final class TemplateDeps {
        public static final String ALWAYS = com.nishiyu.enderframelib.core.dom.TemplateDeps.ALWAYS;
        private final com.nishiyu.enderframelib.core.dom.TemplateDeps delegate = new com.nishiyu.enderframelib.core.dom.TemplateDeps();

        public Set<String> index(HtmlNode root) { return delegate.index(root); }
        public Set<String> lookup(HtmlNode node) { return delegate.lookup(node); }
        public void clear() { delegate.clear(); }

        public static boolean canSkip(Set<String> deps, Set<String> changedKeys) {
            return com.nishiyu.enderframelib.core.dom.TemplateDeps.canSkip(deps, changedKeys);
        }
    }
}
