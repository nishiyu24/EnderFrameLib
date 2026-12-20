package com.nishiyu.enderframelib.client;

import io.github.bulixengine.extension.Extension;
import java.util.List;
import java.util.ServiceLoader;

/**
 * クライアントのセッションのビューへ足す拡張の提供元（{@link ServiceLoader} で見つける）。開発の起動だけにある試験用サイトの振る舞い
 * （{@code mod/src/devTest}。頁の属性で Java の処理をつなぐ）が使い、配布物には提供元が無いので何も足さない。拡張はビューごとに作る
 * （エンジンの {@link Extension} はビューを作るときに 1 回だけ入る）。
 */
public interface SessionExtensions {

    /** セッション {@code sessionId} のビューに足す拡張（ビューを作るたびに呼ぶ）。 */
    Extension extension(String sessionId);

    /** クラスパスにある提供元（MOD の読み込みで 1 度だけ探す。後から変わらない）。 */
    static List<SessionExtensions> provided() {
        return Provided.ALL;
    }

    /** 提供元の一覧を、最初に要るときに 1 度だけ作る。 */
    final class Provided {
        static final List<SessionExtensions> ALL = ServiceLoader.load(SessionExtensions.class, SessionExtensions.class.getClassLoader())
                .stream().map(ServiceLoader.Provider::get).toList();

        private Provided() {}
    }
}
