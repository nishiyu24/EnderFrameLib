package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.host.HttpFetcher;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;

/** yt-dlp の公式の配布元の偽物。取った回数を数え、中身を替えると、新しいリリースが出たことになる。 */
final class FakeReleases implements HttpFetcher {
    byte[] binary;
    boolean offline;
    /** 一覧と違う中身を配る。 */
    boolean broken;
    int sums, downloads;

    FakeReleases(String binary) { release(binary); }

    void release(String text) { binary = text.getBytes(StandardCharsets.UTF_8); }

    @Override public boolean isUrlAllowed(String url) { return true; }

    @Override public byte[] fetchBytes(String url, long max) throws IOException { throw new IOException("not a trusted host: " + url); }

    @Override
    public byte[] fetchBytesFromTrustedHosts(String url, long max, Set<String> hosts) throws IOException {
        sums++;
        check(url, "SHA2-256SUMS", hosts);
        try {
            return (HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(binary)) + "  " + asset() + "\n").getBytes(StandardCharsets.UTF_8);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void downloadFromTrustedHosts(String url, long max, Set<String> hosts, Path target) throws IOException {
        downloads++;
        // Windows は、走っている実行ファイルを入れ替えられない
        if (!YtDlpProvisioner.IN_USE.isWriteLockedByCurrentThread()) throw new IOException("yt-dlp may be running");
        check(url, asset(), hosts);
        Files.write(target, broken ? "cut".getBytes(StandardCharsets.UTF_8) : binary);
    }

    /** 動画の続きは、いつでも読める。 */
    @Override public void streamRange(String url, long max, String range, StreamConsumer consumer) {}

    private void check(String url, String name, Set<String> hosts) throws IOException {
        if (offline) throw new IOException("offline");
        if (!url.equals(YtDlpProvisioner.RELEASE_BASE + name) || !hosts.equals(YtDlpProvisioner.DOWNLOAD_HOSTS)) throw new IOException("not the official release: " + url);
    }

    private static String asset() { return YtDlpProvisioner.assetForCurrentPlatform().assetName(); }
}
