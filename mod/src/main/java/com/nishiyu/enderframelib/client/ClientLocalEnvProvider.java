package com.nishiyu.enderframelib.client;

import io.github.bulixengine.common.LocalEnvironment;
import io.github.bulixengine.core.dom.Bindings;
import io.github.bulixengine.core.dom.node.HtmlNode;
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


    static {
        // 値を写すのは Minecraft のスレッド（全体の文脈）。この型を最初に触るのがセッションの論理のスレッド（ビューの文脈の中）でも、
        // 取り出し口は全体の文脈へ入れる（M6f-7C で最初に触るスレッドが替わり、ビューの文脈へ入ってゲームの値が写らなかった）
        io.github.bulixengine.core.EngineContext.runWith(io.github.bulixengine.core.EngineContext.global(),
                () -> LocalEnvironment.useBaseSource(ClientLocalEnvProvider::captureMinecraftEnv));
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
        io.github.bulixengine.core.EngineContext.runWith(io.github.bulixengine.core.EngineContext.global(),
                () -> LocalEnvironment.registerCustomVariable(key, supplier)); // 全体の文脈へ（呼ぶスレッドに依らない）
    }

    /** 今のテンプレート変数の値（全体の文脈の取り出し口から。Minecraft のスレッドで呼ぶ）。 */
    public static Map<String, String> captureCurrentEnv() {
        @SuppressWarnings("unchecked") Map<String, String>[] out = new Map[1];
        io.github.bulixengine.core.EngineContext.runWith(io.github.bulixengine.core.EngineContext.global(), () -> out[0] = LocalEnvironment.capture());
        return out[0];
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

    public static boolean applyI18nAttributes(HtmlNode vNode) {
        return Bindings.applyI18nAttributes(vNode);
    }

    /** テンプレート変数を写し直す間隔の下限。 */
    static final long ENV_INTERVAL_MS = 100L;

    /**
     * セッションの文書のテンプレート変数を、Minecraft のスレッドが写した値（{@link SessionContext#env}）で書き直す（論理のスレッド。値が
     * まだ届いていなければ何もしない。M3f-9b で Minecraft の状態を論理のスレッドで読まないようにした）。
     */
    public static void tickSessionLocalVariables(SessionContext session, HtmlNode root) {
        Map<String, String> currentEnv = session.env();
        if (root == null || currentEnv == null) return;
        long now = session.nowMs(); // ゲームの時刻（wantsEnv と同じ時計。M6f-7C）
        if (now - session.envLastUpdate() < ENV_INTERVAL_MS) return;
        session.setEnvLastUpdate(now);
        HtmlNode templateRoot = root, virtualRoot = root;

        Set<String> usedKeys = session.envUsedKeys();
        if (usedKeys == null) {
            Set<String> keys = new java.util.HashSet<>();
            Bindings.collectLocalVariableKeys(templateRoot, keys);
            usedKeys = Collections.unmodifiableSet(keys);
            session.setEnvUsedKeys(usedKeys);
        }

        Map<String, String> lastApplied = session.envApplied();
        if (lastApplied != null) {
            boolean anyChanged = false;
            for (String key : usedKeys) {
                if (!Objects.equals(lastApplied.get(key), currentEnv.get(key))) {
                    anyChanged = true;
                    break;
                }
            }
            if (!anyChanged) {
                return;
            }
        }

        session.setEnvApplied(currentEnv);
        if (Bindings.applyLocalVariables(templateRoot, virtualRoot, currentEnv)) {
            session.view().requestFrame();
        }
    }
}
