package com.nishiyu.enderframelib.network;

import java.util.List;

/** {@link WatchEntitiesC2SPacket} の頼み 1 つ: 半径 {@code radius}（ブロック）の中にいる種類 {@code kind} のエンティティの、NBT のパス {@code paths} の値。 */
public record EntitiesAround(TrackedKind kind, double radius, List<String> paths) {}
