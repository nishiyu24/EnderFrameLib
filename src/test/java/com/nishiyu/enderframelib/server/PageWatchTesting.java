package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.resource.FolderWatch;

/** ほかのパッケージの試験から、サーバーの見張り（{@link PageWatch}）を回す。 */
public final class PageWatchTesting {
    private PageWatchTesting() {}

    /** ゲームのフォルダーだけを見る見張り。 */
    public static PageWatch of(FolderWatch folder) { return new PageWatch(folder, false); }

    /** 今のスレッドで 1 回見る。変わったファイルがあったか。 */
    public static boolean look(PageWatch watch) { return watch.lookAtFolder(); }
}
