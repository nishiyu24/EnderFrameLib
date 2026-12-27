package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.extension.HostImage;
import io.github.bulixengine.extension.ImageSource;
import io.github.bulixengine.host.View;

/**
 * MOD のビューの画像の口（公開の {@code View.Builder#images}。M6f-7G-1）: {@code http(s)} の画像は MOD の通信の規則で取り寄せ
 * （{@link WebImages}）、資源パックの名前（{@code 名前空間:パス}）はゲームの資源から読む。{@code data:}・クラスパスはエンジンの既定の読み方、
 * {@code item:}・{@code fluid:} ほか Minecraft が描く画像は拡張のスキーム（{@code McContent}）が答える。
 *
 * <p>ビューごとに 1 つ作る。非同期の取得が届くか失敗したら、その画像を待っていたビューにだけ {@code invalidate().images()} で知らせる（閉じたビューと
 * 前の文書では何も変わらない。以前は global の文脈の固有サイズの登録簿と SVG の取得元をエンジンへ入れ、届くたびに全てのビューを組み直した）。
 * どのスレッドから引かれてもよい（論理の側の採寸と描画の側）。</p>
 */
public final class McImages implements ImageSource {

    private final PackImages pack;
    /** 取得が終わったときの知らせ（同じ待ち手を何度渡しても 1 度だけ呼ばれるよう、1 つの参照を使い回す）。 */
    private final Runnable onArrival = this::arrived;
    /** 結んだビュー（弱い参照: ビューの一覧〈{@code ClientViews}〉がこの口を値に持つので、ビューを生かし続けない）。 */
    private volatile java.lang.ref.WeakReference<View> view = new java.lang.ref.WeakReference<>(null);

    public McImages(PackImages pack) {
        this.pack = pack;
    }

    /** このビューの画像として結ぶ（作ったビューを渡す。届いた知らせの宛先）。 */
    public void attach(View view) {
        this.view = new java.lang.ref.WeakReference<>(view);
    }

    @Override
    public HostImage load(String src) {
        if (src == null || src.isBlank() || src.startsWith("data:")) return null;
        if (src.startsWith("http://") || src.startsWith("https://")) {
            // 遠くの GIF は動画の再生が動かす（固有の大きさも再生が知らせる）ので、画像としては取らない
            return WebImages.isGifName(src) ? null : WebImages.get(src, onArrival);
        }
        return pack.load(src);
    }

    /**
     * 網から取り寄せている途中か。途中だと答えないと、エンジンは答えの無い {@code <img>} へすぐに {@code error} を送る。GIF は動画の再生が成否を
     * 知らせるので、ここでは待たせない。
     */
    @Override
    public boolean isPending(String src) {
        return src != null && WebImages.awaited(src);
    }

    /** 資源パックを読み直した: ビューに画像を引き直させる。 */
    public void resourcesReloaded() {
        arrived();
    }

    private void arrived() {
        View v = view.get();
        if (v != null && !v.isClosed()) v.invalidate().images();
    }
}
