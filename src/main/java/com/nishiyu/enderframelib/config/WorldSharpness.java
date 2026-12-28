package com.nishiyu.enderframelib.config;

/** 世界の画面の細かさ（1 CSS px の画素数。遊ぶ人の設定。EF5-2）。 */
public enum WorldSharpness {
    AUTO("Auto"), ONE("1x"), TWO("2x");

    private final String label;

    WorldSharpness(String label) { this.label = label; }

    @Override public String toString() { return label; }
}
