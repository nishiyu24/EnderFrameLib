/**
 * AI のツール（MCP の、標準入出力のサーバー。EF13-8）のうち、ゲームの外で動く側。AI のツールが DevTools の JAR を {@code java -jar} で動かすので、
 * <b>ここのクラスは JDK だけを使う</b>（Minecraft も Gson も、その場には無い）。ツールの中身は、ゲームの中の {@code devtools.ai} が答える。
 */
package com.nishiyu.enderframelib.devtools.mcp;
