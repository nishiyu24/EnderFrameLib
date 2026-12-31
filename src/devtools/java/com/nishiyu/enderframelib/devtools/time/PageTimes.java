package com.nishiyu.enderframelib.devtools.time;

import com.nishiyu.enderframelib.client.WorkPart;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * ページ 1 枚の時間（EF13-5。{@link PageWork#take} の答え）。
 *
 * @param opening 開くまで（集め始めてから、開きも読み直しもしていなければ null）
 * @param seconds {@code lanes} と {@code gpu} を集めた時間
 * @param lanes   出ている間の仕事の種類ごと（していなければ入れない）
 * @param slow    1 フレームの線を越えた仕事（新しい順。覚えるのは {@link PageWork#KEPT_SLOW} 個まで）
 * @param slowAll 線を越えた仕事の数の全部
 */
public record PageTimes(@Nullable Opening opening, double seconds, List<Lane> lanes, Gpu gpu, List<Slow> slow, int slowAll) {
    /** 60 fps に間に合う時間（ミリ秒）。 */
    public static final double LINE_MS = 1000 / 60.0;

    /**
     * 開くように頼んでから、初めて絵が出るまで。
     *
     * @param shown  絵が出たか（出ていなければ、ページを組み終わるまで）
     * @param spans  帯（時刻の順。隙間も重なりも無く、合計が {@code ms}）
     * @param stages 段ごとの合計（初めに現れた順）
     * @param images 取り寄せた画像が届いた時刻（{@code ms} より後のこともある。届いた順）
     */
    public record Opening(double ms, boolean shown, List<Span> spans, List<Stage> stages, List<Arrival> images) {}

    /** 帯の 1 切れ（頼んでからの時刻）。 */
    public record Span(PageStage stage, double from, double ms) {}

    /** @param at 頼んでからの時間 */
    public record Arrival(String image, double at) {}

    /**
     * 段 1 つの合計。
     *
     * @param names 何の仕事か（ファイルの名前など）ごとの時間。長い順
     */
    public record Stage(PageStage stage, double ms, Map<String, Double> names) {}

    /**
     * 仕事の種類 1 つ。
     *
     * @param part   {@link WorkPart#FRAME}・{@link WorkPart#JOB}・{@link WorkPart#DRAW}
     * @param ms     1 回の平均
     * @param most   一番長かった 1 回
     * @param stages 1 回の平均の内訳（長い順）
     */
    public record Lane(WorkPart part, int count, double ms, double most, List<Stage> stages) {}

    /** GPU の、1 回の描き直しの平均。 */
    public record Gpu(long count, double ms) {}

    /**
     * 線を越えた仕事 1 つ。
     *
     * @param stages 内訳（長い順）
     */
    public record Slow(WorkPart part, double ms, List<Stage> stages) {}

    /** 一番長い段（待つだけの {@link PageStage#REST} を除く。無ければ null）。 */
    public static @Nullable Stage longest(List<Stage> stages) {
        return stages.stream().filter(each -> each.stage != PageStage.REST).max(Comparator.comparingDouble(Stage::ms)).orElse(null);
    }

    /** 段ごとに足す所。 */
    static final class Sums {
        /** 1 つの段で覚える名前の数。 */
        private static final int MOST_NAMES = 50;

        private final Map<PageStage, Double> stages = new LinkedHashMap<>();
        private final Map<PageStage, Map<String, Double>> names = new LinkedHashMap<>();

        Sums add(List<PageSplit.Segment> split) {
            for (PageSplit.Segment each : split) {
                stages.merge(each.stage(), each.ms(), Double::sum);
                Map<String, Double> of = names.computeIfAbsent(each.stage(), stage -> new LinkedHashMap<>());
                if (!each.what().isEmpty() && (of.size() < MOST_NAMES || of.containsKey(each.what()))) of.merge(each.what(), each.ms(), Double::sum);
            }
            return this;
        }

        /** {@code count} 回の平均。初めに現れた順。 */
        List<Stage> stages(int count) {
            List<Stage> all = new ArrayList<>();
            stages.forEach((stage, ms) -> {
                Map<String, Double> longestFirst = new LinkedHashMap<>();
                names.get(stage).entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).forEach(each -> longestFirst.put(each.getKey(), each.getValue() / count));
                all.add(new Stage(stage, ms / count, longestFirst));
            });
            return all;
        }

        List<Stage> longestFirst(int count) { return stages(count).stream().sorted(Comparator.comparingDouble(Stage::ms).reversed()).toList(); }
    }
}
