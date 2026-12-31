package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.SlotRule;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import dev.latvian.mods.kubejs.typings.Info;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** スクリプトから見た、枠の決まり（{@link SlotRule}）。スクリプトの関数の失敗は、KubeJS の記録へ出す。 */
public final class ScriptSlot {
    private final SlotRule rule;

    ScriptSlot(SlotRule rule) {
        this.rule = rule;
    }

    @Info("Only these items can be put in: slot.accepts('#minecraft:coals').")
    public ScriptSlot accepts(Ingredient items) {
        rule.accepts(items);
        return this;
    }

    @Info("Only items for which the function answers true can be put in.")
    public ScriptSlot acceptsIf(KubeJSContext cx, Predicate<ItemStack> test) {
        ScriptCall call = new ScriptCall(cx, "slot.acceptsIf", false);
        rule.acceptsIf(stack -> call.ask(() -> test.test(stack), false));
        return this;
    }

    @Info("Nothing can be put in, such as the result of a machine.")
    public ScriptSlot takeOnly() {
        rule.takeOnly();
        return this;
    }

    @Info("The item can only be looked at.")
    public ScriptSlot viewOnly() {
        rule.viewOnly();
        return this;
    }

    @Info("The most items the slot takes.")
    public ScriptSlot max(KubeJSContext cx, int count) {
        ScriptCall.checked(cx, () -> rule.max(count));
        return this;
    }

    @Info("Shift-click does not put items in here.")
    public ScriptSlot noShiftClick() {
        rule.noShiftClick();
        return this;
    }

    @Info("Runs when a player has taken items out: slot.onTake((player, item) => {}).")
    public ScriptSlot onTake(KubeJSContext cx, BiConsumer<ServerPlayer, ItemStack> handler) {
        ScriptCall call = new ScriptCall(cx, "slot.onTake", false);
        rule.onTake((player, stack) -> call.run(() -> handler.accept(player, stack)));
        return this;
    }
}
