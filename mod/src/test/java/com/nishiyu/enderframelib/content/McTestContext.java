package com.nishiyu.enderframelib.content;

import io.github.bulixengine.common.ExtensionInstaller;
import io.github.bulixengine.core.EngineContext;
import io.github.bulixengine.core.dom.node.HostVocabulary;
import java.util.List;
import java.util.function.Supplier;

/**
 * 試験の補助: MOD の独自要素（{@link McHostElements}）を入れた文脈の中で内部の部品を動かす。以前は MOD の起動が global の文脈へ入れて
 * いた（{@code installGlobal}。M6f-7E で消した。ゲームの中はエンジンの既定の拡張で入る）。この文脈は試験の呼び出しの間だけ効く。
 */
public final class McTestContext {
    private McTestContext() {}

    /** MOD の独自要素の語彙。 */
    public static final HostVocabulary VOCABULARY = ExtensionInstaller.install(List.of(new McHostElements()), HostVocabulary.EMPTY).vocabulary();

    private static final EngineContext CONTEXT = new EngineContext(EngineContext.global().host().withVocabulary(VOCABULARY));

    /** {@code body} を MOD の独自要素を知る文脈で動かす。 */
    public static <T> T call(Supplier<T> body) {
        try {
            return EngineContext.callWith(CONTEXT, body::get);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
