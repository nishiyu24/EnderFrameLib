package com.nishiyu.enderframelib.resource;

import com.nishiyu.enderframelib.loader.Loader;
import java.util.Set;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.Resource;

/**
 * ページがどこから来たか（EF10-4）。ファイルを読んだ所で決め、本文と一緒に運ぶ（{@link SourcedText}）。名前では決めない: サーバーの資源パックは、手元の
 * ファイルと同じ名前で上書きできる。サーバーから届く値の中にも、これを選ぶ欄は無い。
 */
public enum PageOrigin {
    /** 手元: MOD の JAR か、プレイヤーが自分で入れた資源パックのファイル。 */
    OWN,
    /** サーバーが送ったか配ったもの。どこから来たか分からないもの（Java が渡した文字列など）も、これにする。 */
    SERVER;

    /** プレイヤーが入れたパック（{@code DEFAULT}。MOD の JAR も）と、ゲームに付いてくるパック。ほかの印は、知らないものも含めて手元とみなさない。 */
    private static final Set<PackSource> OWN_PACKS = Set.of(PackSource.DEFAULT, PackSource.BUILT_IN, PackSource.FEATURE);

    /** 資源パックかデータパックのファイル {@code file} の出どころ。MOD のパックの印は、ローダーが自分のものに付け替えることがあるので、名前で見分ける。 */
    public static PageOrigin of(Resource file) {
        return OWN_PACKS.contains(file.source().location().source()) || !Loader.modsOf(file.sourcePackId()).isEmpty() ? OWN : SERVER;
    }
}
