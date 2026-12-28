package com.nishiyu.enderframelib.devtest.compat;

import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

/**
 * 「なし」と「あり」を数フレームごとに切り替えて測った値から、「あり」の分だけを取り出す（EF0-1）。隣どうしを比べるので、ほかの仕事や GPU の速さが
 * ゆっくり変わっても、両方に同じだけ乗って消える。値だけの計算。
 *
 * @param value 隣どうしの中央値の差の、中央値（ms）
 * @param low   その 95 % の範囲（組を選び直して求める）
 */
record PerfDiff(double value, double low, double high) {
    /** 切り替えるまでのフレーム数と、切り替えた直後に捨てる数（たまっていた描き直しと、GPU が後から追いつく分）。 */
    static final int BLOCK = 16, SKIP = 4;
    private static final int AGAIN = 1000;

    /** {@code frame} 番目（0 から）のフレームは「あり」か。 */
    static boolean on(int frame) { return frame / BLOCK % 2 == 1; }

    /** フレームの順に並んだ値の、初めの {@code count} 個から求める。 */
    static PerfDiff of(double[] frames, int count) {
        int pairs = count / (2 * BLOCK);
        if (pairs == 0) return new PerfDiff(Double.NaN, Double.NaN, Double.NaN);
        double[] each = new double[pairs];
        for (int i = 0; i < pairs; i++) {
            int off = i * 2 * BLOCK, on = off + BLOCK;
            each[i] = median(Arrays.copyOfRange(frames, on + SKIP, on + BLOCK)) - median(Arrays.copyOfRange(frames, off + SKIP, off + BLOCK));
        }
        Random random = new Random(1);
        double[] again = new double[AGAIN], pick = new double[pairs];
        for (int i = 0; i < AGAIN; i++) {
            for (int j = 0; j < pairs; j++) pick[j] = each[random.nextInt(pairs)];
            again[i] = median(pick);
        }
        Arrays.sort(again);
        return new PerfDiff(median(each), again[AGAIN / 40], again[AGAIN - 1 - AGAIN / 40]);
    }

    private static double median(double[] v) {
        double[] s = v.clone();
        Arrays.sort(s);
        return (s[(s.length - 1) / 2] + s[s.length / 2]) / 2;
    }

    @Override
    public String toString() { return String.format(Locale.ROOT, "%.3f ms（%.3f〜%.3f）", value, low, high); }

    /** 範囲の全てが線の内なら合、全てが外なら否。線をまたげば、合否を付けない。 */
    String verdict(double limit) { return high <= limit ? "pass" : low > limit ? "FAIL" : "undecided"; }
}
