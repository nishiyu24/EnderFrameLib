package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.server.HologramRegistry.ServerHologram;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * コマンドでワールドに出したものの保存（オーバーワールドの {@link SavedData}。EF2-8）: ホログラムと、アイテム・ホログラム・
 * {@code /ef session load} のページがどの UI の何の大きさか。以前は登録簿にしか無く、サーバーを起動し直すと、ホログラムは消え、
 * アイテムの画面は空になった。ページの中身は保存しない（見る人が来たときに、UI の HTML から読む）。
 */
final class SavedDisplays extends SavedData {
    private static final String DATA_NAME = "enderframelib_displays";
    private static final Factory<SavedDisplays> FACTORY = new Factory<>(SavedDisplays::new, SavedDisplays::read, null);

    /** データパックの UI を映すページ。 */
    record Page(ResourceLocation ui, int width, int height) {}

    private final Map<String, Page> pages = new LinkedHashMap<>();
    private final Map<String, ServerHologram> holograms = new LinkedHashMap<>();

    /** {@code server} のワールドの保存。無ければ null（サーバーの無い単体試験）。 */
    static @Nullable SavedDisplays of(@Nullable MinecraftServer server) {
        return server != null && server.overworld() != null ? server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME) : null;
    }

    static SavedDisplays read(CompoundTag tag, HolderLookup.Provider registries) {
        SavedDisplays saved = new SavedDisplays();
        for (Tag t : tag.getList("Pages", Tag.TAG_COMPOUND)) {
            CompoundTag page = (CompoundTag) t;
            ResourceLocation ui = ResourceLocation.tryParse(page.getString("Ui"));
            String id = page.getString("Session");
            if (ui != null && UiIds.isValid(id)) saved.pages.put(id, new Page(ui, page.getInt("W"), page.getInt("H")));
        }
        for (Tag t : tag.getList("Holograms", Tag.TAG_COMPOUND)) {
            ServerHologram hologram = ServerHologram.load((CompoundTag) t);
            if (hologram != null) saved.holograms.put(hologram.id(), hologram);
        }
        return saved;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag pageList = new ListTag();
        pages.forEach((id, page) -> {
            CompoundTag t = new CompoundTag();
            t.putString("Session", id);
            t.putString("Ui", page.ui().toString());
            t.putInt("W", page.width());
            t.putInt("H", page.height());
            pageList.add(t);
        });
        tag.put("Pages", pageList);
        ListTag hologramList = new ListTag();
        for (ServerHologram hologram : holograms.values()) hologramList.add(hologram.save());
        tag.put("Holograms", hologramList);
        return tag;
    }

    void putPage(String sessionId, Page page) {
        if (!page.equals(pages.put(sessionId, page))) setDirty();
    }

    @Nullable
    Page page(String sessionId) {
        return pages.get(sessionId);
    }

    void removePage(String sessionId) {
        if (pages.remove(sessionId) != null) setDirty();
    }

    void removeAllPages() {
        if (pages.isEmpty()) return;
        pages.clear();
        setDirty();
    }

    void putHologram(ServerHologram hologram) {
        if (!hologram.equals(holograms.put(hologram.id(), hologram))) setDirty();
    }

    void removeHologram(String id) {
        if (holograms.remove(id) != null) setDirty();
    }

    void removeAllHolograms() {
        if (holograms.isEmpty()) return;
        holograms.clear();
        setDirty();
    }

    /** 保存してあったホログラムを登録し直す（サーバーの起動時。プレイヤーにはログイン時に届く）。 */
    void registerHolograms() {
        holograms.values().forEach(HologramRegistry::register);
    }
}
