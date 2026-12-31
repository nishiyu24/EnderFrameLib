package com.nishiyu.enderframelib.mc;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.TagValueOutput;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** 形の変わった呼び出し（改名の表 {@code src/mc/26.renames} が、1.21.1 の書き方からここへ替える）。 */
public final class Mc {
    private Mc() {}

    /** コマンドの権限の段（0〜4）が {@code level} 以上か。 */
    public static boolean allowed(CommandSourceStack source, int level) {
        return level <= 0 || source.permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.byId(level)));
    }

    /** コマンドの権限の段（0〜4）{@code level} までの権限。 */
    public static PermissionSet permissions(int level) {
        return LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level));
    }

    /** 文字列ならその中身、ほかは書き出した形（{@code 20.0f}）。 */
    public static String text(Tag tag) {
        return tag.asString().orElseGet(tag::toString);
    }

    /** 一覧の要素の種類（空なら 0）。26 の一覧は種類を混ぜられるが、送る形は 1 つの種類しか持てない。 */
    public static byte elementType(ListTag list) {
        byte type = list.isEmpty() ? Tag.TAG_END : list.get(0).getId();
        for (Tag tag : list) if (tag.getId() != type) throw new IllegalArgumentException("a list with elements of different types: " + list);
        return type;
    }

    /** エンティティの全ての値。 */
    public static CompoundTag saved(Entity entity) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        entity.saveWithoutId(out);
        return out.buildResult();
    }

    /** 開発の起動で、MOD の ID ごとのビルドの出力（まだ調べていない。保存したらすぐ出す仕組みは動かない）。 */
    public static Map<String, List<Path>> modFolders() {
        return Map.of();
    }
}
