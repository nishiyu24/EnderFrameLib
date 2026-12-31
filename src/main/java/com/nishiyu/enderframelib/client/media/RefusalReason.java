package com.nishiyu.enderframelib.client.media;

/** ページの画像・動画が出ない理由のうち、プレイヤーに知らせるもの（{@link Refusal}。EF5-3）。 */
public enum RefusalReason {
    /** 外部のメディアが切れているか、許すサイトの一覧に無い。どちらも、このサイトを許せば出る。 */
    SITE,
    /** YouTube の再生（yt-dlp）を許していないか、動画を流すサイトが許す一覧に無い。 */
    YOUTUBE,
    /** 許してあるが、yt-dlp が動画の URL を出さなかった。 */
    YOUTUBE_FAILED,
    /** {@link #YOUTUBE_FAILED} のうち、利用者が置いた yt-dlp が古い。消せば、新しいものを EnderFrameLib が置く（EF5-4）。 */
    YOUTUBE_OLD;

    /** 設定の画面で許せば出るか。 */
    public boolean allowable() { return this == SITE || this == YOUTUBE; }
}
