package com.nishiyu.enderframelib.client.media;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.io.File;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MOD の外部メディア（画像・SVG・動画・yt-dlp）の設定。設定の画面と設定ファイルが {@code EnderFrameClientInit} 経由で書き、
 * 取得（{@link MediaHttp}）・画像（{@link WebImages}）・動画（{@link OsVideoDecoder}。再生はエンジンの標準の {@code <video>}）が読む。
 * M6e で {@code WebMediaManager} から分けた。
 */
public final class MediaSettings {

    private MediaSettings() {}

    /** 外の動画の文脈（ホットバーの面・スピーカー）。差し込む MOD が無ければ null。 */
    public interface ExternalVideoContext {
        boolean isYouTubeSupportEnabled();

        List<String> getActiveSessionIdsFromHotbar();

        boolean isScreenOrSpeaker(BlockPos pos);

        float getSpeakerMaxDistance(BlockPos pos);
    }

    public static ExternalVideoContext externalContext = null;

    /**
     * 外部 HTTP(S) メディアを許可するか。既定は無効で、{@code mod:} / {@code mc:} などの
     * ローカルの資源（MOD と資源パックの {@code 名前空間:パス}。動画は M6f-7H-7B から）だけが動く。有効化は利用者の明示的な設定変更を必要とする。
     */
    public static volatile boolean allowExternalMedia = false;
    /** YouTube の URL を yt-dlp で解くか（外部のプログラムの取得と実行への同意。既定は無効）。 */
    public static volatile boolean allowYtDlp = false;
    public static volatile boolean blockPrivateNetworkAccess = true;
    public static volatile long maxImageDownloadBytes = 10L * 1024L * 1024L; // 最大10MB
    /** 1 本の動画で読む位置の上限（先頭からのバイト数。越えた先は読まず、そこで終わる。ディスクへは保存しない。M6i ④） */
    public static volatile long maxVideoDownloadBytes = 512L * 1024L * 1024L;
    /** Mod API から追加する許可ドメイン。空なら「公開アドレスならどこでも」を意味する。 */
    public static final Set<String> ALLOWED_DOMAINS = ConcurrentHashMap.newKeySet();
    /** 設定ファイル（allowedMediaDomains）由来の許可ドメイン。設定再読込時は丸ごと差し替える。 */
    public static volatile Set<String> CONFIG_ALLOWED_DOMAINS = Set.of();

    /**
     * URL の事前検査。実際の取得は {@link MediaHttp} が同じ検査をやり直し、
     * その場で解決した {@link java.net.InetAddress} へ直接接続する（DNS Rebinding 対策）。
     */
    public static boolean isUrlSafe(String urlString) {
        return MediaHttp.isUrlAllowed(urlString);
    }

    /** yt-dlp を使ってよいか（外部メディア・yt-dlp・差し込まれた文脈の全てが許す）。呼ぶたびに読む。 */
    static boolean ytDlpEnabled() {
        ExternalVideoContext ctx = externalContext;
        return allowExternalMedia && allowYtDlp && (ctx == null || ctx.isYouTubeSupportEnabled());
    }

    /** yt-dlp と動画の写しを置くディレクトリ（ゲームのディレクトリの {@code enderframelib}）。 */
    static File dataDirectory() { return dataDirectory(Minecraft.getInstance().gameDirectory); }

    static File dataDirectory(File gameDirectory) { return new File(gameDirectory, "enderframelib"); }
}
