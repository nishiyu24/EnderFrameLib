package com.nishiyu.enderframelib.client.renderer.surface;

/**
 * 今の霧の中で、ワールドの面がどれだけ見えるか（EF5-5）。面を貼るシェーダーは霧を知らないので、以前は霧や盲目の中でも光って見えた。面を溶かすと、
 * 同じ霧で染まった後ろのブロックが見えるので、霧の色を混ぜたのと同じに見える。式は Minecraft の {@code fog.glsl}（{@code fog_distance} と
 * {@code linear_fog_fade}）と同じ。
 *
 * @param cylinder 水平と縦の遠い方で測るか（そうでなければ、まっすぐの距離）
 */
public record SurfaceFog(float start, float end, boolean cylinder) {
    public static final SurfaceFog NONE = new SurfaceFog(Float.MAX_VALUE, Float.MAX_VALUE, false);

    /** カメラから見た点 {@code (x, y, z)} の見え方（1 ならそのまま、0 なら霧の色だけ）。 */
    public float clear(float x, float y, float z) {
        double distance = cylinder ? Math.max(Math.hypot(x, z), Math.abs(y)) : Math.sqrt(x * x + y * y + z * z);
        if (distance <= start) return 1f;
        if (distance >= end) return 0f;
        double t = (distance - end) / (start - end);
        return (float) (t * t * (3 - 2 * t));
    }
}
