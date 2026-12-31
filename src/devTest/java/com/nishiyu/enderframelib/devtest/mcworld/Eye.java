package com.nishiyu.enderframelib.devtest.mcworld;

import org.joml.Quaternionf;

/**
 * 1 フレーム分の見え方（不変。Minecraft のスレッドが作り、論理の側と別のスレッドが読む）。色は表示の値（0〜1）。
 *
 * @param rotation カメラの向き（-Z が前、+Y が上）
 * @param fov      縦の画角（度）
 * @param pixels   中のワールドを映す窓の高さ（画素）
 * @param aspect   その窓の縦横の比（幅 ÷ 高さ）
 * @param tick     ワールドに入ってからの刻み（動く絵）
 * @param light    本物の光の表（{@code (ブロック << 4 | 空) × 3}）
 * @param fog      霧の色 rgb と、始まり・終わりの距離
 * @param inside   目が、向こうの見えないブロックの中にある（見えない区画を隠さない）
 * @param water    目が水の中にある
 */
record Eye(double x, double y, double z, Quaternionf rotation, float fov, int pixels, float aspect, long tick, double[] light, float[] fog, SkyLook sky, boolean inside, boolean water) {

    /**
     * 空の見え方。
     *
     * @param kind       0 = 無い（霧の色だけ）、1 = 昼夜のある空、2 = エンドの空
     * @param rgb        天頂の色
     * @param fog        空の霧の始まり・終わりの距離
     * @param sunrise    朝焼け・夕焼けの色 rgba（無ければ null）
     * @param turn       天球の回転（1 = 一周）
     * @param east       朝焼けの側か（偽なら夕焼けの側）
     * @param clear      雨でない割合
     * @param stars      星の明るさ
     * @param cloudY     雲の高さ（無ければ NaN）
     * @param cloud      雲の色
     * @param cloudShift 雲が流れた長さ（ブロック）
     * @param flatClouds 雲が板か（設定「速い」）
     * @param below      地平の高さより下にいる
     */
    record SkyLook(int kind, float[] rgb, float[] fog, float[] sunrise, float turn, boolean east, float clear, int moon, float stars,
                   float cloudY, float[] cloud, double cloudShift, boolean flatClouds, boolean below) { }
}
