package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.api.Ui;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/** UI の ID と動作の名前の形。クライアントから届いた字句をそのまま鍵にしないための、最低の条件もここ。 */
@ApiStatus.Internal
public final class UiIds {

    private static final int MAX_LENGTH = 128;
    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z0-9_.:,/\\-]{1," + MAX_LENGTH + "}");
    private static final Pattern VALID_ACTION = Pattern.compile("[A-Za-z0-9_./\\-]{1," + MAX_LENGTH + "}");
    /** ブロックの ID の頭（{@link Ui.Template#blockInstanceId}）。 */
    private static final String BLOCK_PREFIX = "block:";

    private UiIds() {}

    public static boolean isValid(@Nullable String id) {
        return id != null && VALID_ID.matcher(id).matches();
    }

    /** 動作の名前（{@code 名前:引数} を分けた後）として使える形か。 */
    public static boolean isValidAction(@Nullable String name) {
        return name != null && VALID_ACTION.matcher(name).matches();
    }

    /** {@code player} だけの UI の ID。{@code base} は使える字だけにし、長ければ縮める。 */
    public static String personal(String base, ServerPlayer player) {
        String owner = "_" + player.getUUID().toString().replace("-", "");
        String name = base.replaceAll("[^A-Za-z0-9_.:,/\\-]", "_");
        int room = MAX_LENGTH - owner.length();
        if (name.length() > room) {
            String hash = "_" + Integer.toHexString(name.hashCode()); // 頭が同じ長い名前を区別する
            name = name.substring(0, room - hash.length()) + hash;
        }
        return name + owner;
    }

    /** 場所を含む ID（{@link Ui.Template#blockInstanceId}）か。 */
    public static boolean isBlock(@Nullable String id) {
        return id != null && id.startsWith(BLOCK_PREFIX);
    }

    /**
     * ブロックの ID を、ディメンションと座標に戻す。ID はクライアントの値なので、作る側が出す形そのものだけを受け付ける（同じ場所を別の
     * 文字列で指せないように）。ディメンションの名前にも {@code /} がありうる。
     */
    public static @Nullable GlobalPos parseBlock(@Nullable String id) {
        if (!isBlock(id)) return null;
        int slash = id.lastIndexOf('/');
        if (slash < BLOCK_PREFIX.length()) return null;
        ResourceLocation dimension = ResourceLocation.tryParse(id.substring(BLOCK_PREFIX.length(), slash));
        String[] coords = id.substring(slash + 1).split(",", -1);
        if (dimension == null || coords.length != 3) return null;
        try {
            BlockPos pos = new BlockPos(Integer.parseInt(coords[0]), Integer.parseInt(coords[1]), Integer.parseInt(coords[2]));
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dimension);
            return id.equals(Ui.Template.blockInstanceId(key, pos)) ? GlobalPos.of(key, pos) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** ブロックの ID が {@code level} の中を指していればその座標。別のディメンション・形の違う ID なら null（EF2-6）。 */
    public static @Nullable BlockPos blockPosIn(@Nullable Level level, String id) {
        GlobalPos at = parseBlock(id);
        return at != null && level != null && at.dimension() == level.dimension() ? at.pos() : null;
    }
}
