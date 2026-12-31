package com.nishiyu.enderframelib.client;

import java.util.List;

/**
 * {@link PageConsole} の 1 行。
 *
 * @param number   行の番号（同じ行を続けて出した間は、替わらない）
 * @param place    出した所（{@code mymod:ui/shop.html:12}。分からなければ空）
 * @param times    続けて出した回数
 * @param elements 出した値の中の要素
 */
public record ConsoleLine(long number, ConsoleLevel level, String text, String place, int times, List<ConsoleElement> elements) {}
