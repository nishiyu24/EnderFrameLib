package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.server.HologramRegistry.ServerHologram;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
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
    @DisplayName("コマンドで出したページとホログラムは、ワールドの保存を往復する。読めない記録は捨てる")
    void displaysSurviveSaving() {
        SavedDisplays saved = new SavedDisplays();
        ResourceLocation ui = ResourceLocation.parse("mymod:board"), overworld = ResourceLocation.parse("minecraft:overworld");
        ServerHologram hologram = new ServerHologram("h", overworld, "holo_h", 1.5, -2, 3, 2f, 1f, 90f, false, true);
        saved.putPage("holo_h", new SavedDisplays.Page(ui, 320, 200));
        saved.putHologram(hologram);
        CompoundTag tag = saved.save(new CompoundTag(), null);
        CompoundTag broken = new CompoundTag();
        broken.putString("Session", "no such/ <id>");
        tag.getList("Pages", Tag.TAG_COMPOUND).add(broken);
        tag.getList("Holograms", Tag.TAG_COMPOUND).add(new CompoundTag());

        SavedDisplays read = SavedDisplays.read(tag, null);
        assertEquals(new SavedDisplays.Page(ui, 320, 200), read.page("holo_h"));
        read.registerHolograms();
        assertEquals(List.of(hologram), List.copyOf(HologramRegistry.all()));

        read.removePage("holo_h");
        read.removeHologram("h");
        assertTrue(read.isDirty());
        SavedDisplays empty = SavedDisplays.read(read.save(new CompoundTag(), null), null);
        assertNull(empty.page("holo_h"));
    }
}
