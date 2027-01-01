package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

/** ブロックに貼った画面を置く・ページを映す・片付ける。コマンド（{@link ScreenCommands}）、制御棒、KubeJS の連携が使う（EF12-2 で分けた）。 */
public final class BlockScreens {

    private BlockScreens() {}

    /** {@code origin} を左下にして、{@code block} を {@code width}×{@code height} 個並べた画面を置いて結び、その画面（master）を返す。ページはまだ映さない。 */
    public static @Nullable EnderScreenBlockEntity place(ServerLevel level, Block block, BlockPos origin, Direction facing, int width, int height) {
        BlockState state = block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        Direction right = facing.getCounterClockWise();
        for (int dy = 0; dy < height; dy++) {
            for (int dx = 0; dx < width; dx++) {
                BlockPos p = origin.relative(right, dx).above(dy);
                level.setBlock(p, state, 3);
                if (level.getBlockEntity(p) instanceof EnderScreenBlockEntity be) be.setFacing(facing); // 前の形のブロックが、もうそこにあるとき
            }
        }
        EnderScreenBlockEntity.draw(level, origin);
        return masterAt(level, origin);
    }

    /** {@code pos} のブロックが入っている画面の、ページを持つブロック（master）。画面でなければ null。 */
    public static @Nullable EnderScreenBlockEntity masterAt(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof EnderScreenBlockEntity screen)) return null;
        BlockPos master = screen.getScreenMasterPos() != null ? screen.getScreenMasterPos() : pos;
        return level.getBlockEntity(master) instanceof EnderScreenBlockEntity be ? be : null;
    }

    /**
     * 画面（master）にページ {@code uiId} を映す。テンプレートを映していた画面もページに替える。
     *
     * @param pxW     ページの幅（CSS px）。0 なら画面の大きさから決める。{@code pxH} も同じ
     * @param session ページの ID。空なら今のまま（初めは、置いた場所から決まる）
     * @return 同じ ID がほかのテンプレートの状態で、映せなければ false
     */
    public static boolean show(EnderScreenBlockEntity master, ResourceLocation uiId, int pxW, int pxH, String session) {
        if (!session.isEmpty()) master.setCustomSessionId(session);
        master.setCustomTemplateId(null);
        master.setDatapackUi(uiId.toString(),
                pxW > 0 ? pxW : Math.max(EnderFrameCommands.MIN_SIZE, master.getScreenWidth() * master.getPixelsPerBlock()),
                pxH > 0 ? pxH : Math.max(EnderFrameCommands.MIN_SIZE, master.getScreenHeight() * master.getPixelsPerBlock()));
        return reloadPage(master);
    }

    /**
     * ブロックスクリーン（master）のセッションが無い（または空の）ときだけ、{@code datapackUiId} の HTML を読み込む。
     * 既にあれば大きさだけ合わせる。チャンクがプレイヤーに送られたとき・画面の形が変わったときに呼ばれる。
     *
     * <p>以前はここで毎回 HTML を読み直していた。そのためプレイヤーがチャンクに入るたびにページが初期状態へ戻り、
     * 見ている全員へ文書全体が送り直されて、クライアントが組み直しで重くなっていた。</p>
     */
    public static boolean ensurePage(EnderScreenBlockEntity be) {
        return loadPage(be, false);
    }

    /** {@code datapackUiId} の HTML を今読み込む（サイトを割り当て直したとき・コマンドで読み込むとき）。 */
    public static boolean reloadPage(EnderScreenBlockEntity be) {
        return loadPage(be, true);
    }

    private static boolean loadPage(EnderScreenBlockEntity be, boolean force) {
        if (be == null || !be.isMaster()) return false;
        String uiIdStr = be.getDatapackUiId();
        if (uiIdStr == null || uiIdStr.isEmpty()) return false;
        ResourceLocation uiId = ResourceLocation.tryParse(uiIdStr);
        if (uiId == null) return false;

        String sessionId = be.getSessionId();
        if (!UiIds.isValid(sessionId)) return false;

        int w = be.getUiWidth() > 0 ? be.getUiWidth() : Math.max(EnderFrameCommands.MIN_SIZE, be.getScreenWidth() * be.getPixelsPerBlock());
        int h = be.getUiHeight() > 0 ? be.getUiHeight() : Math.max(EnderFrameCommands.MIN_SIZE, be.getScreenHeight() * be.getPixelsPerBlock());

        UIStateImpl existing = UIStateManager.find(sessionId);
        if (existing != null && !existing.hasPage()) return false; // 同じ ID の、ほかのテンプレートの状態。消さない（EF6-2）
        if (existing != null && existing.isLoaded() && !force) {
            existing.resize(w, h);
            return true;
        }
        return UiOpener.loadUi(sessionId, uiId, w, h) != null;
    }

    /** {@code pos} の画面をほどく（{@code destroy} ならブロックも消す）。画面の左下の場所を返す。画面でなければ null。 */
    public static @Nullable BlockPos clear(ServerLevel level, BlockPos pos, boolean destroy) {
        if (!(level.getBlockEntity(pos) instanceof EnderScreenBlockEntity screenBe)) return null;
        BlockPos masterPos = screenBe.getScreenMasterPos() != null ? screenBe.getScreenMasterPos() : pos;
        Direction facing = screenBe.getFacing();
        Direction right = facing.getCounterClockWise();
        int w = screenBe.getScreenWidth();
        int h = screenBe.getScreenHeight();
        boolean wasActive = screenBe.isActive();

        screenBe.clearScreen();

        if (destroy) {
            if (wasActive) {
                for (int dy = 0; dy < h; dy++) {
                    for (int dx = 0; dx < w; dx++) {
                        BlockPos p = masterPos.relative(right, dx).above(dy);
                        if (level.getBlockEntity(p) instanceof EnderScreenBlockEntity) {
                            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                        }
                    }
                }
            } else {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        return masterPos;
    }
}
