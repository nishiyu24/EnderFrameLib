package com.nishiyu.enderframelib;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ページの動画の参照の検査（M6f-7H-7B）。サンプルの動画は MOD の資源（{@code enderframelib:media/…}）か、版を固定した URL で指す。
 *
 * <ul>
 *   <li>{@code <video src>} が資源の名前（{@code 名前空間:パス}）なら、その資源 {@code assets/<名前空間>/<パス>} がある。</li>
 *   <li>GitHub の生のファイル（{@code raw.githubusercontent.com/<持ち主>/<リポジトリ>/<参照>/…}）の参照はコミットの 40 桁の
 *   ハッシュ（枝の名前は分割や枝の作り直しで消える。旧リポジトリの {@code dev/core/…} に依っていた）。</li>
 * </ul>
 */
final class MediaReferences {
    private static final Pattern VIDEO_SRC = Pattern.compile("(?is)<video\\b[^>]*?\\ssrc\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern RAW_GITHUB = Pattern.compile("https?://raw\\.githubusercontent\\.com/[^/\\s\"']+/[^/\\s\"']+/([^/\\s\"']+)/");
    private static final Pattern RESOURCE_NAME = Pattern.compile("([a-z0-9_.-]+):([a-z0-9_./-]+)");

    private MediaReferences() {
    }

    /**
     * @param where          ページの名前（報告用）
     * @param html           ページの本文
     * @param resourceExists {@code assets/<名前空間>/<パス>} があるか（名前空間の資源を見られないなら null を返す述語でよい）
     * @return 見つけた欠陥（空なら合格）
     */
    static List<String> problems(String where, String html, Predicate<String> resourceExists) {
        List<String> problems = new ArrayList<>();
        Matcher raw = RAW_GITHUB.matcher(html);
        while (raw.find()) {
            if (!raw.group(1).matches("[0-9a-f]{40}")) {
                problems.add(where + ": 版を固定していない GitHub の URL（参照 " + raw.group(1) + "）: " + raw.group());
            }
        }
        Matcher video = VIDEO_SRC.matcher(html);
        while (video.find()) {
            String src = video.group(1);
            Matcher name = RESOURCE_NAME.matcher(src);
            if (src.contains("://") || !name.matches()) continue;
            String asset = "assets/" + name.group(1) + "/" + name.group(2);
            if (!resourceExists.test(asset)) problems.add(where + ": 動画の資源 " + src + " が無い（" + asset + "）");
        }
        return problems;
    }
}
