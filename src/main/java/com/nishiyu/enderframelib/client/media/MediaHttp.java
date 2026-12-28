package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.host.HttpFetcher;
import io.github.bulixengine.host.NetworkPolicy;

import java.io.IOException;
import java.util.Set;

/**
 * 外部メディア取得の入口。実体はエンジンの公開の取得の口 {@link HttpFetcher}（SSRF 対策・転送の 1 段ごとの確かめ・DNS を引き直さない接続。
 * M6f-7G-4 で内部の {@code SafeHttpClient} から移した）で、ここは {@link MediaSettings} の設定値を {@link NetworkPolicy} として渡すだけ。
 * 画像・SVG・動画の範囲取得・yt-dlp 取得が同じ検査を通る。
 */
final class MediaHttp {

    /** MOD の通信の規則（設定を取得のたびに読む）: 外部メディアの許可・私設網の遮断・許可ドメイン（API と設定。どちらも空なら全て許す）。 */
    private static final NetworkPolicy POLICY = new Rules();

    private static class Rules implements NetworkPolicy {
        @Override public boolean allowExternal() { return MediaSettings.allowExternalMedia; }
        @Override public boolean blockPrivate() { return MediaSettings.blockPrivateNetworkAccess; }

        @Override
        public boolean isHostAllowed(String host) {
            Set<String> configRules = MediaSettings.CONFIG_ALLOWED_DOMAINS;
            boolean any = !MediaSettings.ALLOWED_DOMAINS.isEmpty() || !configRules.isEmpty();
            for (String rule : MediaSettings.ALLOWED_DOMAINS) {
                if (NetworkPolicy.matchesDomain(rule, host)) return true;
            }
            for (String rule : configRules) {
                if (NetworkPolicy.matchesDomain(rule, host)) return true;
            }
            return !any;
        }
    }

    /** 許すサイトの一覧に無いホストで止まった（{@code host} は、転送の先のことがある）。 */
    static final class SiteRefused extends IOException {
        final String host;

        SiteRefused(String host, IOException cause) {
            super(cause.getMessage() + ": " + host, cause);
            this.host = host;
        }
    }

    private static final HttpFetcher CLIENT = HttpFetcher.create(POLICY);

    private MediaHttp() {}

    /** 動画の範囲取得・yt-dlp 取得などへ渡す共有の取得の口（設定値は呼び出しごとに読む）。 */
    static HttpFetcher shared() {
        return CLIENT;
    }

    static boolean isUrlAllowed(String urlString) {
        return CLIENT.isUrlAllowed(urlString);
    }

    /** 許すサイトの一覧で、{@code host} を許すか（名前だけを見る。DNS は引かない）。 */
    static boolean allowsSite(String host) { return POLICY.isHostAllowed(host); }

    /** 本文を取る。許すサイトの一覧で止まったら {@link SiteRefused}（EF5-3）。 */
    static byte[] fetchBytes(String urlString, long maxBytes) throws IOException {
        String[] refused = new String[1];
        NetworkPolicy watched = new Rules() {
            @Override
            public boolean isHostAllowed(String host) {
                boolean allowed = super.isHostAllowed(host);
                if (!allowed) refused[0] = host;
                return allowed;
            }
        };
        try {
            return HttpFetcher.create(watched).fetchBytes(urlString, maxBytes);
        } catch (IOException e) {
            throw refused[0] == null ? e : new SiteRefused(refused[0], e);
        }
    }

    /** 本文をメモリに持たずに流す（動画の範囲取得。転送を解いた最終の URL は短い間覚える）。 */
    static void streamRange(String urlString, long maxBytes, String rangeHeader, HttpFetcher.StreamConsumer consumer)
            throws IOException {
        CLIENT.streamRange(urlString, maxBytes, rangeHeader, consumer);
    }
}
