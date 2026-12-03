package com.nishiyu.enderframelib.content;

import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.server.ScreenCommands;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * ディスプレイブロックのブロックエンティティ。ひな形（{@link EnderScreenBlockEntity}）の上に、
 * 制御棒で選んだサイト（{@link #getDatapackUiId()}）を、画面の形が決まるたびに読み込む動きだけを足す。
 */
public class DisplayBlockEntity extends EnderScreenBlockEntity {

    /** 1 ブロックあたりのレイアウトの画素数。1×1 で 384×384、2×1 で 768×384 のページとして組む。 */
    public static final int PIXELS_PER_BLOCK = 384;

    public DisplayBlockEntity(BlockPos pos, BlockState state) {
        super(EnderFrameContent.DISPLAY_BLOCK_ENTITY, pos, state);
    }

    @Override
    public int getPixelsPerBlock() {
        return PIXELS_PER_BLOCK;
    }

    /** 遠くから見たときの単色（画面の縁の色に近い暗い青）。 */
    @Override
    public int getLodColor() {
        return 0xFF1B2433;
    }

    /**
     * 小さい画面は遠くでは読めないので、早めに単色（{@link #getLodColor()}）へ切り替える。
     * 1 ブロックで 24m、2 ブロックで 48m、3 ブロック以上はブロック画面の描画の上限（64m）まで。
     */
    @Override
    public double getLodDistance() {
        return Math.min(64.0, 24.0 * Math.max(getScreenWidth(), getScreenHeight()));
    }

    @Override
    protected void onScreenFormed(int width, int height) {
        if (getDatapackUiId() != null) {
            ScreenCommands.ensureBlockScreenSessionLoaded(this);
        }
    }
}
