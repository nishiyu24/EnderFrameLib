package com.nishiyu.enderframelib.client.media;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** プレイヤーの設定か yt-dlp のせいで、ページに出ない画像・動画の理由と、そのサイトの名前（EF5-3）。無い画像や壊れた動画は、プレイヤーには直せないので数えない。 */
public record Refusal(RefusalReason why, String site) {
    public static final String YOUTUBE_SITE = "youtube.com";
    /** YouTube の動画そのものを流すサイト（yt-dlp の答えの URL）。 */
    public static final String YOUTUBE_STREAMS = "googlevideo.com";
    /** サイトの名前はサーバーのページが決め、知らせと設定の画面に出すので、名前に使える文字だけにする。 */
    private static final Pattern NAME = Pattern.compile("[a-z0-9.-]{1,253}");

    /** 読めなかった画像 {@code src} の理由（プレイヤーに直せなければ null）。 */
    static @Nullable Refusal ofImage(String src) {
        String site = site(src);
        if (site == null) return null;
        if (!allowed(site)) return new Refusal(RefusalReason.SITE, site);
        String next = WebImages.refusedRedirect(src);
        return next == null || allowed(next) || !NAME.matcher(next).matches() ? null : new Refusal(RefusalReason.SITE, next);
    }

    /** 開けなかった動画 {@code src} の理由（プレイヤーに直せなければ null）。 */
    static @Nullable Refusal ofVideo(String src) {
        String site = site(src);
        if (site == null) return null;
        if (!YtDlpResolver.isYouTubeUrl(src)) return allowed(site) ? null : new Refusal(RefusalReason.SITE, site);
        MediaSettings.ExternalVideoContext context = MediaSettings.externalContext;
        if (context != null && !context.isYouTubeSupportEnabled()) return null; // ほかの MOD が切っている
        if (!MediaSettings.ytDlpEnabled() || !allowed(site) || !allowed(YOUTUBE_STREAMS)) return new Refusal(RefusalReason.YOUTUBE, YOUTUBE_SITE);
        RefusalReason why = YtDlpResolver.failure(src);
        return why == null ? null : new Refusal(why, YOUTUBE_SITE);
    }

    private static boolean allowed(String site) { return MediaSettings.allowExternalMedia && MediaHttp.allowsSite(site); }

    private static @Nullable String site(@Nullable String src) {
        if (src == null) return null;
        String host;
        try {
            host = new URI(src.trim()).getHost();
        } catch (URISyntaxException e) {
            return null;
        }
        if (host == null) return null;
        host = host.toLowerCase(Locale.ROOT);
        while (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        return NAME.matcher(host).matches() ? host : null;
    }
}
