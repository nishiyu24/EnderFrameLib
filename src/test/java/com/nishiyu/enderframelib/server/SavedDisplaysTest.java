package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.server.HologramRegistry.ServerHologram;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

/** コマンドで出したページとホログラムの保存（EF2-8）。 */
class SavedDisplaysTest {

    @BeforeEach
    @AfterEach
    void clear() {
        EnderFrameServerState.clearAll();
    }

    @Test
    @DisplayName("コマンドで出したページとホログラムは、ワールドの保存を往復する。読めない記録は使わない")
    void displaysSurviveSaving() {
        SavedDisplays saved = new SavedDisplays();
        ResourceLocation ui = ResourceLocation.parse("mymod:board");
        ServerHologram hologram = new ServerHologram("h", new Hologram("holo_h", Level.OVERWORLD, new Vec3(1.5, -2, 3), 2f, 1f, 90f, -60f, 15f, false, null, Double.POSITIVE_INFINITY, true));
        ServerHologram label = new ServerHologram("tag", new Hologram("holo_tag", null, new Vec3(0, 2.5, 0), 2f, 1f, 0f, 0f, 0f, true, new java.util.UUID(3, 4), 24, false));
        saved.putPage("holo_h", new SavedDisplays.Page(ui, 320, 200));
        saved.putHologram(hologram);
        saved.putHologram(label);
        CompoundTag tag = saved.save(new CompoundTag(), null);
        CompoundTag broken = new CompoundTag();
        broken.putString("Session", "no such/ <id>");
        tag.getList("Pages", Tag.TAG_COMPOUND).add(broken);
        tag.getList("Holograms", Tag.TAG_COMPOUND).add(new CompoundTag());

        SavedDisplays read = SavedDisplays.read(tag, null);
        assertEquals(new SavedDisplays.Page(ui, 320, 200), read.page("holo_h"));
        read.registerHolograms();
        assertEquals(java.util.Set.of(hologram, label), java.util.Set.copyOf(HologramRegistry.all()));

        read.removePage("holo_h");
        read.removeHologram("h");
        read.removeHologram("tag");
        assertTrue(read.isDirty());
        SavedDisplays empty = SavedDisplays.read(read.save(new CompoundTag(), null), null);
        assertNull(empty.page("holo_h"));
    }

    /** 新しい版が書いた記録のように、この版で読めないものも、保存し直して失わない。全部消すときは、一緒に消す（EF2-21）。 */
    @Test
    void recordsThisVersionCannotReadStayInTheSave() {
        CompoundTag page = new CompoundTag(), hologram = new CompoundTag(), tag = new SavedDisplays().save(new CompoundTag(), null);
        page.putString("Source", "a later way to say where the page comes from");
        hologram.putString("HologramId", "h");
        hologram.putString("Anchor", "a later way to say where it is");
        assertEquals(1, tag.getInt("Format"));
        tag.putInt("Format", 99);
        tag.put("Pages", listOf(page));
        tag.put("Holograms", listOf(hologram));

        SavedDisplays read = SavedDisplays.read(tag, null);
        read.registerHolograms();
        assertEquals(0, HologramRegistry.count());
        read.putPage("holo_h", new SavedDisplays.Page(ResourceLocation.parse("mymod:board"), 320, 200));
        CompoundTag again = read.save(new CompoundTag(), null);
        assertEquals(2, again.getList("Pages", Tag.TAG_COMPOUND).size());
        assertTrue(again.getList("Pages", Tag.TAG_COMPOUND).contains(page));
        assertEquals(listOf(hologram), again.getList("Holograms", Tag.TAG_COMPOUND));

        SavedDisplays cleared = SavedDisplays.read(again, null);
        cleared.removeAllPages();
        cleared.removeAllHolograms();
        assertTrue(cleared.isDirty());
        CompoundTag empty = cleared.save(new CompoundTag(), null);
        assertEquals(0, empty.getList("Pages", Tag.TAG_COMPOUND).size() + empty.getList("Holograms", Tag.TAG_COMPOUND).size());
    }

    private static ListTag listOf(CompoundTag tag) {
        ListTag list = new ListTag();
        list.add(tag);
        return list;
    }

    /** 傾きと相手を持つ前に保存したワールドも読める。置き場所も相手も無い記録は捨てる（EF14-2）。 */
    @Test
    void hologramsSavedBeforeTheyCouldTiltAreStillRead() {
        CompoundTag old = new ServerHologram("h", Hologram.at("holo_h", new Vec3(1, 2, 3), 2f, 1f).in(Level.NETHER).asBillboard()).save();
        for (String since : List.of("Pitch", "Roll")) old.remove(since);
        assertEquals(new ServerHologram("h", Hologram.at("holo_h", new Vec3(1, 2, 3), 2f, 1f).in(Level.NETHER).asBillboard()), ServerHologram.load(old));
        old.putString("Follows", "not a uuid");
        assertNull(ServerHologram.load(old).page().follows());
        old.remove("Dimension");
        assertNull(ServerHologram.load(old));
    }
}
