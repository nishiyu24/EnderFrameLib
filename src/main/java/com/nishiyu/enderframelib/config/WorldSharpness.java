package com.nishiyu.enderframelib.config;

/** ワールドの画面の細かさ（1 CSS px の画素数。プレイヤーの設定。EF5-2）。 */
public enum WorldSharpness {
    AUTO("Auto"), ONE("1x"), TWO("2x");

    private final String label;

    WorldSharpness(String label) { this.label = label; }

    @Override public String toString() { return label; }
}
