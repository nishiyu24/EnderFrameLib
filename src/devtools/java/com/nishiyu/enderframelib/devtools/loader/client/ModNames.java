package com.nishiyu.enderframelib.devtools.loader.client;

import java.util.HashMap;
import java.util.Map;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.ModFileScanData;
import org.jetbrains.annotations.Nullable;

/** クラスが、どの MOD のものか（ローダーが起動のときに調べた、JAR の中のクラスの一覧から）。Minecraft のスレッドだけ。 */
public final class ModNames {
    /** パッケージ → MOD の ID。初めて聞かれたときに作る。 */
    private @Nullable Map<String, String> owners;

    /** {@code type} の MOD の ID（分からなければ空）。 */
    public String of(Class<?> type) {
        String name = type.getName(), in = type.getPackageName();
        if (name.startsWith("net.minecraft.") || name.startsWith("com.mojang.")) return "minecraft";
        if (name.startsWith("net.neoforged.")) return "neoforge";
        if (owners == null) owners = read();
        return owners.getOrDefault(in, "");
    }

    private static Map<String, String> read() {
        Map<String, String> owners = new HashMap<>();
        for (IModFileInfo file : ModList.get().getModFiles()) {
            ModFileScanData scan = file.getFile().getScanResult();
            if (file.getMods().isEmpty() || scan == null) continue;
            String id = file.getMods().getFirst().getModId();
            for (ModFileScanData.ClassData each : scan.getClasses()) {
                String name = each.clazz().getClassName();
                owners.putIfAbsent(name.substring(0, Math.max(0, name.lastIndexOf('.'))), id);
            }
        }
        return owners;
    }
}
