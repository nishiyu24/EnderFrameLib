package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.PageMenu;
import dev.latvian.mods.kubejs.level.LevelBlock;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import dev.latvian.mods.kubejs.typings.Info;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** スクリプトから見た、ページのアイテム（{@link PageMenu}）。 */
public final class ScriptMenu {
    final PageMenu menu = PageMenu.create();

    ScriptMenu() {}

    private ScriptMenu with(KubeJSContext cx, Supplier<PageMenu> change) {
        ScriptCall.checked(cx, change);
        return this;
    }

    @Info("Adds a slot, shown by <mc-slot index=\"0\"></mc-slot> for the first one, \"1\" for the second and so on. The inventory is EnderFrame.inventory(9) or block.inventory.")
    public ScriptMenu slot(KubeJSContext cx, Object inventory, int index) { return slot(cx, inventory, index, rule -> {}); }

    @Info("Adds a slot with a rule: menu.slot(items, 0, slot => slot.accepts('#minecraft:coals').max(16)).")
    public ScriptMenu slot(KubeJSContext cx, Object inventory, int index, Consumer<ScriptSlot> rule) {
        return with(cx, () -> menu.slot(KubeInventory.of(inventory), index, slot -> rule.accept(new ScriptSlot(slot))));
    }

    @Info("Adds all slots of an inventory.")
    public ScriptMenu slots(KubeJSContext cx, Object inventory) { return slots(cx, inventory, rule -> {}); }

    @Info("Adds all slots of an inventory with the same rule.")
    public ScriptMenu slots(KubeJSContext cx, Object inventory, Consumer<ScriptSlot> rule) {
        return with(cx, () -> menu.slots(KubeInventory.of(inventory), slot -> rule.accept(new ScriptSlot(slot))));
    }

    @Info("Leaves out the slots of the player's inventory.")
    public ScriptMenu withoutInventory() {
        menu.withoutInventory();
        return this;
    }

    @Info("A value of the page that follows something: menu.value('progress', () => machine.progress). Asked in every tick while the page is open.")
    public ScriptMenu value(KubeJSContext cx, String key, Supplier<Object> value) {
        ScriptCall call = new ScriptCall(cx, "menu.value('" + key + "')", true);
        Object[] last = {null}; // 読めなかった tick は、前の値のまま
        menu.value(key, () -> last[0] = call.ask(() -> ScriptValues.plain(key, value.get()), last[0]));
        return this;
    }

    @Info("The size of the page in pixels. 176 by 166, the size of a chest, when not set.")
    public ScriptMenu size(KubeJSContext cx, int width, int height) { return with(cx, () -> menu.size(width, height)); }

    @Info("What the narrator reads when the page has no <title>.")
    public ScriptMenu title(Component title) {
        menu.title(title);
        return this;
    }

    @Info("Closes the page when this block is gone or too far away. Not needed when its inventory has a slot here.")
    public ScriptMenu at(KubeJSContext cx, LevelBlock block) {
        return with(cx, () -> {
            BlockEntity entity = block.getEntity();
            if (entity == null) throw new IllegalArgumentException("the block at " + block.getPos().toShortString() + " has no block entity. Use menu.validWhile(player => …) for other blocks");
            return menu.at(entity);
        });
    }

    @Info("Closes the page when the function answers false. Asked in every tick.")
    public ScriptMenu validWhile(KubeJSContext cx, Predicate<ServerPlayer> condition) {
        ScriptCall call = new ScriptCall(cx, "menu.validWhile", false);
        menu.validWhile(player -> call.ask(() -> condition.test(player), false));
        return this;
    }

    @Info("Gives the items of this inventory back to the player when the page closes, as a crafting table does.")
    public ScriptMenu giveBack(KubeJSContext cx, Object inventory) { return with(cx, () -> menu.giveBack(KubeInventory.of(inventory))); }

    @Info("Runs when the page has closed: menu.onClose(player => {}). It can open the next page.")
    public ScriptMenu onClose(KubeJSContext cx, Consumer<ServerPlayer> handler) {
        ScriptCall call = new ScriptCall(cx, "menu.onClose", false);
        menu.onClose(player -> call.run(() -> handler.accept(player)));
        return this;
    }
}
