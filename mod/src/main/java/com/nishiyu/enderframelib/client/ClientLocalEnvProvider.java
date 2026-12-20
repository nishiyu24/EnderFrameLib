package com.nishiyu.enderframelib.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ClientLocalEnvProvider {


    /** 利用者が登録した変数（キーは {@code @} 無し）。M6f-7D でエンジンの文脈の欄から MOD へ移した（変数を解くのは MOD だけ）。 */
    private static final Map<String, Supplier<String>> CUSTOM = new ConcurrentHashMap<>();

    static {
        // 画面の状態の束縛（エンジンの公開の状態）の翻訳の字句と属性はゲームの言語で訳す
        io.github.bulixengine.core.EngineContext.global().updateHost(h -> h.withI18nResolver(ClientLocalEnvProvider::translateKey));
        io.github.bulixengine.core.EngineContext.global().updateHost(h -> h.withI18nFormatter(ClientLocalEnvProvider::translateKey));
    }

    public static String translateKey(String key, Object[] args) {
        if (key == null || key.isEmpty()) return "";
        try {
            return I18n.get(key, args);
        } catch (Throwable t) {
            return key;
        }
    }

    public static String translateKey(String key) {
        if (key == null || key.isEmpty()) return "";
        try {
            return I18n.get(key);
        } catch (Throwable t) {
            return key;
        }
    }

    /**
     * クライアント固有のカスタム環境変数サプライヤを登録する。
     * <p>
     * 登録された変数は、HTML/CSS テンプレート中のプレースホルダ（{@code {{@key}}}）や
     * スタイルシートのローカル変数として参照できる。キーの先頭に {@code @} が付いていても内部で正規化される。
     *
     * @param key 変数名（例: {@code "player_mana"} または {@code "@player_mana"}）
     * @param supplier 変数の現在値を返すサプライヤ。null の場合は登録を無視する
     */
    public static void registerCustomVariable(String key, Supplier<String> supplier) {
        if (key == null || supplier == null) return;
        CUSTOM.put(key.startsWith("@") ? key.substring(1) : key, supplier);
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

    /** テンプレート変数を写し直す間隔の下限。 */
    static final long ENV_INTERVAL_MS = 100L;
}
