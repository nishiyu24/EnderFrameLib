package com.nishiyu.enderframelib.client;

import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import java.util.Collections;
import java.util.HashMap;
import java.util.IllegalFormatException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public class ClientLocalEnvProvider {

    /** 利用者が登録した変数（キーは {@code @} 無し）。M6f-7D でエンジンの文脈の欄から MOD へ移した（変数を解くのは MOD だけ）。 */
    private static final Map<String, Supplier<String>> CUSTOM = new ConcurrentHashMap<>();

    /** 鍵 {@code key} の、今の言語の文に {@code args} を入れたもの。入れられなければ（文に合う値が無い、値を取らない文に {@code %} がある）文のまま。 */
    public static String translateKey(String key, Object[] args) {
        if (key == null || key.isEmpty()) return "";
        String text = Language.getInstance().getOrDefault(key);
        try {
            return String.format(text, args);
        } catch (IllegalFormatException e) {
            return text;
        }
    }

    /** 値を渡さずに引く。値の入る文は {@code %s} を残して返す（エンジンがページの値を入れる）。 */
    public static String translateKey(String key) {
        return translateKey(key, new Object[0]);
    }

    /** ほかの MOD の変数を足す・外す（公開の口は {@code EnderFrameClientAPI#registerVariable}）。キーの先頭の {@code @} は有っても無くてもよい。 */
    public static void registerCustomVariable(String key, Supplier<String> supplier) {
        CUSTOM.put(bareKey(key), supplier);
    }

    public static void unregisterCustomVariable(String key) {
        CUSTOM.remove(bareKey(key));
    }

    private static String bareKey(String key) {
        return key.startsWith("@") ? key.substring(1) : key;
    }

    /** 登録した変数を全て外す（試験用）。 */
    public static void clearCustomVariables() {
        CUSTOM.clear();
    }

    /** 今のテンプレート変数の値（キーは {@code @} 付き。Minecraft のスレッドで呼ぶ）。ゲームが無ければ言語 {@code en_us}・60 FPS。 */
    public static Map<String, String> captureCurrentEnv() {
        Map<String, String> env = new HashMap<>();
        Map<String, String> base = null;
        try {
            base = captureMinecraftEnv();
        } catch (RuntimeException | LinkageError ignored) {
            // ゲームの外（試験）では既定値
        }
        if (base == null) {
            env.put("@lang", "en_us");
            env.put("@fps", "60");
        } else {
            env.putAll(base);
        }
        for (Map.Entry<String, Supplier<String>> e : CUSTOM.entrySet()) {
            try {
                String v = e.getValue().get();
                env.put("@" + e.getKey(), v != null ? v : "");
            } catch (RuntimeException ignored) {
                // 利用者の変数が投げたら載せない
            }
        }
        return Collections.unmodifiableMap(env);
    }

    /** Minecraft のクライアント状態から基本の変数を集める。Minecraft が無ければ null（既定値が使われる）。 */
    private static Map<String, String> captureMinecraftEnv() {
        Minecraft mc = null;
        try {
            mc = Minecraft.getInstance();
        } catch (Throwable ignored) {
        }

        Map<String, String> env = new HashMap<>();
        if (mc == null) return null;

        String lang = (mc.getLanguageManager() != null && mc.getLanguageManager().getSelected() != null)
                ? mc.getLanguageManager().getSelected() : "en_us";
        env.put("@lang", lang);
        env.put("@fps", String.valueOf(mc.getFps()));

        if (mc.player != null && mc.level != null) {
            Player p = mc.player;
            Level level = mc.level;

            env.put("@player_name", p.getName().getString());
            env.put("@player_uuid", p.getStringUUID());
            env.put("@hp", String.valueOf((int) Math.ceil(p.getHealth())));
            env.put("@max_hp", String.valueOf((int) Math.ceil(p.getMaxHealth())));
            env.put("@hp_percent", String.valueOf(Math.round((p.getHealth() / Math.max(1f, p.getMaxHealth())) * 100)));
            env.put("@food", String.valueOf(p.getFoodData().getFoodLevel()));
            env.put("@armor", String.valueOf(p.getArmorValue()));
            env.put("@xp_level", String.valueOf(p.experienceLevel));
            env.put("@air", String.valueOf(p.getAirSupply()));

            BlockPos pos = p.blockPosition();
            env.put("@x", String.valueOf(pos.getX()));
            env.put("@y", String.valueOf(pos.getY()));
            env.put("@z", String.valueOf(pos.getZ()));
            env.put("@dimension", level.dimension().location().toString());

            Holder<Biome> biomeHolder = level.getBiome(pos);
            String biomeName = biomeHolder.unwrapKey().map(k -> k.location().getPath()).orElse("unknown");
            env.put("@biome", biomeName);

            long dayTime = (level.getDayTime() + 6000) % 24000;
            int hours = (int) (dayTime / 1000);
            int minutes = (int) ((dayTime % 1000) * 60 / 1000);
            env.put("@time", String.format("%02d:%02d", hours, minutes));

            ItemStack mainHand = p.getMainHandItem();
            if (!mainHand.isEmpty()) {
                ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(mainHand.getItem());
                env.put("@held_item", itemId.toString());
                env.put("@held_item_name", mainHand.getHoverName().getString());
                env.put("@held_item_count", String.valueOf(mainHand.getCount()));
            } else {
                env.put("@held_item", "minecraft:air");
                env.put("@held_item_name", "");
                env.put("@held_item_count", "0");
            }
        }

        return env;
    }

    /** テンプレート変数をコピーし直す間隔の下限。 */
    static final long ENV_INTERVAL_MS = 100L;
}
