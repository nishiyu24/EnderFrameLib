package com.nishiyu.enderframelib.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.nishiyu.enderframelib.api.template.EnderScreenBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Set;

/**
 * 画面のブロックは、アイテムに書いてあるデータを、OP が置いたときだけ受け入れる（EF1-16）。1.21.1 ではブロックエンティティが答えるが、26 は種類に聞く。
 * 種類は、画面を使う MOD が自分で作るので、作り方に頼らず、画面のブロックの種類なら全てそうする。
 */
@Mixin(BlockEntityType.class)
public abstract class ScreenDataMixin {
    @Shadow @Final private Set<Block> validBlocks;

    @ModifyReturnValue(method = "onlyOpCanSetNbt", at = @At("RETURN"))
    private boolean enderframelib$orAScreen(boolean onlyOps) {
        return onlyOps || validBlocks.stream().anyMatch(EnderScreenBlock.class::isInstance);
    }
}
