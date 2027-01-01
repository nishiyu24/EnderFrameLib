package com.nishiyu.enderframelib.api.template;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.api.state.UIState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * インタラクティブなブロック画面のひな形（ブロックエンティティ側）。
 *
 * <p>同じ向きで平面に隣り合った {@link EnderScreenBlock} が、欠けのない長方形になると 1 枚の画面にまとまる
 * （左下が master）。長方形にならないとき（L 字など）は、各ブロックが 1×1 の画面になる。
 * 構成するブロックが 1 つでも壊れると、その画面のセッションは捨てられ、残りのブロックは初期化される（何も映さない）。
 * ブロックを置いただけでは何も映らない。{@link #draw(Level, BlockPos...)} の命令を出すと、つながったブロックが画面になる。
 * 向き・サイズ・画面の中の場所は NBT とブロック更新パケットで同期される。</p>
 *
 * <p>{@code /clone} や構造物でコピーした画面は、元とは別の画面になり、保存した値も別に持つ（{@link #setCustomSessionId} で ID を決めた画面だけは、
 * 元と同じページを映す）。画面の一部だけをコピーしたときは、コピーしたブロックがそれぞれ 1×1 の画面になる。</p>
 *
 * <p>使う側が書くのは、{@code BlockEntityType} の登録と、必要なら {@link #getSessionId()} /
 * {@link #onScreenFormed(int, int)} の上書きだけ。表示（{@code BlockSurfaceRenderer}）と入力
 * （視線のヒット判定・入力欄）は、{@link WebScreenBlockEntity} を実装していれば自動で働く。</p>
 */
@ApiStatus.AvailableSince("1.1")
public class EnderScreenBlockEntity extends BlockEntity implements WebScreenBlockEntity {

    /** 1 枚の画面の最大の幅・高さ（ブロック数）。これを超える長方形は 1×1 に分かれる。 */
    public static final int MAX_SIZE = 16;

    private Direction facing = Direction.NORTH;
    private BlockPos masterPos;
    private int width = 1;
    private int height = 1;
    /** 描く命令（{@link #draw}）を受けて画面になっているか。そうでないブロックは何も映さず、入力も受けない。 */
    private boolean drawn;
    /** コマンドや外部から明示的に指定されたセッション ID（null なら座標から決まる既定 ID）。 */
    private String customSessionId;
    /** コマンドや外部から明示的に指定されたクライアントテンプレート ID。 */
    private String customTemplateId;
    /** コマンドやデータパックから指定された UI リソース ID（{@code onScreenFormed} 等での自動読込用）。 */
    private String datapackUiId;
    private int uiWidth;
    private int uiHeight;
    /** 読み込んだ（または最後に保存した）テンプレートの状態。状態が作られるときに戻す。 */
    private CompoundTag savedState;
    /** {@link #savedState} のテンプレート（null なら分からない。この欄の無い版で保存したもの）。 */
    private String savedTemplate;
    private UIState liveState;
    /** 動いているワールドへ読み込まれた後（コピー・構造物・データつきのアイテム）、画面がそろっているかをまだ確かめていない。 */
    private boolean unchecked;

    public EnderScreenBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    // ------------------------------------------------------------------
    // WebScreenBlockEntity
    // ------------------------------------------------------------------

    @Override
    public boolean isMaster() {
        return drawn && (masterPos == null || masterPos.equals(worldPosition));
    }

    @Override
    public boolean isActive() {
        return drawn;
    }

    @Override
    public BlockPos getScreenMasterPos() {
        return masterPos != null ? masterPos : worldPosition;
    }

    @Override
    public Direction getFacing() {
        return facing;
    }

    @Override
    public int getScreenWidth() {
        return width;
    }

    @Override
    public int getScreenHeight() {
        return height;
    }

    /**
     * 画面のセッション ID。既定は master の位置から作る（画面ごとに別のセッション）。
     * 固定のセッションを使いたい MOD は上書きする。{@link #getTemplateId()} を返すときは、テンプレートの状態の
     * インスタンス ID（ディメンションと master の位置から決まる）になる。
     */
    @Override
    public String getSessionId() {
        BlockPos master = getScreenMasterPos();
        if (level != null && getTemplateId() != null) return Ui.Template.blockInstanceId(level.dimension(), master);
        if (level != null && !master.equals(worldPosition)
                && level.getBlockEntity(master) instanceof EnderScreenBlockEntity masterBe
                && masterBe.customSessionId != null && !masterBe.customSessionId.isEmpty()) {
            return masterBe.customSessionId;
        }
        if (customSessionId != null && !customSessionId.isEmpty()) return customSessionId;
        String dimension = level != null ? level.dimension().location().toString().replaceAll("[^a-z0-9_-]", "_") : "unknown";
        return "screen_" + dimension + "_" + master.getX() + "_" + master.getY() + "_" + master.getZ();
    }

    // ------------------------------------------------------------------
    // テンプレートで動かす画面
    // ------------------------------------------------------------------

    /**
     * 画面を動かすクライアント側のテンプレート（例: {@code "mymod:panel"}）。上書きすると、{@link #screenState()} の値だけでこの画面を
     * 動かす。{@code null}（既定）なら、サーバーがページを渡す {@link #getSessionId()} の UI を映す。
     */
    @Override
    public @Nullable String getTemplateId() {
        BlockPos master = getScreenMasterPos();
        if (level != null && !master.equals(worldPosition)
                && level.getBlockEntity(master) instanceof EnderScreenBlockEntity masterBe
                && masterBe.customTemplateId != null && !masterBe.customTemplateId.isEmpty()) {
            return masterBe.customTemplateId;
        }
        return (customTemplateId != null && !customTemplateId.isEmpty()) ? customTemplateId : null;
    }

    /** 画面のセッション ID を上書き設定する（null または空文字で座標ベースの既定 ID に戻す）。 */
    public void setCustomSessionId(@Nullable String sessionId) {
        this.customSessionId = (sessionId != null && !sessionId.isEmpty()) ? sessionId : null;
        markChangedAndSync();
        if (getTemplateId() == null) refreshSurface(); // テンプレートの画面の ID は変わらない
    }

    public @Nullable String getCustomSessionId() {
        return customSessionId;
    }

    /**
     * 画面のクライアントテンプレート ID を設定する（null または空文字で解除）。前と違えば、前のテンプレートの状態（値も）を捨て、画面を
     * 見ているプレイヤーに新しいものを見せる。
     */
    public void setCustomTemplateId(@Nullable String templateId) {
        String before = getTemplateId();
        this.customTemplateId = (templateId != null && !templateId.isEmpty()) ? templateId : null;
        markChangedAndSync();
        if (level == null || level.isClientSide) return;
        if (before != null && !before.equals(getTemplateId())) {
            savedState = null;
            liveState = null;
            EnderFrameAPI.get().discardSurface(this);
        }
        refreshSurface();
    }

    /** データパック UI の ID とレイアウト解像度を設定する。 */
    public void setDatapackUi(@Nullable String uiId, int uiWidth, int uiHeight) {
        this.datapackUiId = (uiId != null && !uiId.isEmpty()) ? uiId : null;
        this.uiWidth = Math.max(0, uiWidth);
        this.uiHeight = Math.max(0, uiHeight);
        markChangedAndSync();
    }

    public @Nullable String getDatapackUiId() {
        return datapackUiId;
    }

    public int getUiWidth() {
        return uiWidth;
    }

    public int getUiHeight() {
        return uiHeight;
    }

    /**
     * テンプレートの画面の状態（master のものを共有する）。値を {@code set} すると、その tick の終わりに画面を見ている
     * プレイヤーへ差分だけが届き、クリックなどは {@code onAction} に届く。サーバー側でだけ呼ぶこと。
     *
     * @throws IllegalStateException {@link #getTemplateId()} が {@code null}、またはレベルに置かれていないとき
     */
    public UIState screenState() {
        String templateId = getTemplateId();
        if (templateId == null || level == null || level.isClientSide) {
            throw new IllegalStateException("screenState() needs a template id and a server level");
        }
        BlockEntity master = level.getBlockEntity(getScreenMasterPos());
        return EnderFrameAPI.get().stateOf(master != null ? master : this, templateId);
    }

    // ------------------------------------------------------------------
    // フック（サーバー側）
    // ------------------------------------------------------------------

    /**
     * テンプレートの状態が作られるたびに（置いた後・チャンクを読み込んだ後の最初の利用で）、master だけに呼ばれる。
     * 呼ばれる時点で、NBT に保存してあった値は戻してある。足りない値の初期化と {@code onAction} の登録をここで行う。
     * 状態の全ての値はこのブロックエンティティの NBT に保存される。
     */
    protected void onScreenState(UIState state) {
    }

    @Override
    public final void onStateCreated(UIState state) {
        liveState = state;
        if (savedState != null && (savedTemplate == null || savedTemplate.equals(state.templateId()))) state.load(savedState);
        onScreenState(state);
    }

    /**
     * 画面の形が決まったとき（置いた・壊した・隣が変わった後）に、master だけに呼ばれる。
     * セッションを読み込む、または大きさを合わせ直す場所。幅・高さはブロック数。
     *
     * <p>サーバーを起動し直した後は、画面のチャンクが初めてプレイヤーに送られるときにも呼ばれる（セッションがまだ無ければ）。画面をコピーした後も同じ。
     * 何度呼ばれてもよいように、ブロックの保存した値からページを作る。</p>
     */
    protected void onScreenFormed(int width, int height) {
    }

    /** 映すセッションが無くなっているので、もう一度 {@link #onScreenFormed} を呼ぶ（以前は、起動し直すと画面が空のままになった。EF2-8）。 */
    @ApiStatus.Internal
    public final void formScreenAgain() {
        if (level != null && !level.isClientSide && isMaster() && isActive()) onScreenFormed(getScreenWidth(), getScreenHeight());
    }

    // ------------------------------------------------------------------
    // 向きとマルチブロック
    // ------------------------------------------------------------------

    /** 向きだけを変える（ネットワークは組み直さない）。続けて {@link #draw(Level, BlockPos...)} を呼ぶ。 */
    public void setFacing(Direction facing) {
        if (facing == null || facing.getAxis().isVertical()) facing = Direction.NORTH;
        this.facing = facing;
        markChangedAndSync();
    }

    /** 画面の平面の中で、このブロックに隣り合う 4 つの位置。 */
    public List<BlockPos> neighborsInPlane() {
        Direction right = facing.getCounterClockWise();
        return List.of(worldPosition.relative(right), worldPosition.relative(right.getOpposite()),
                worldPosition.above(), worldPosition.below());
    }

    /** この画面（master から右へ幅、上へ高さ）の全ブロックの位置。 */
    List<BlockPos> screenBlocks() {
        List<BlockPos> out = new ArrayList<>();
        Direction right = facing.getCounterClockWise();
        BlockPos origin = getScreenMasterPos();
        for (int u = 0; u < width; u++) {
            for (int v = 0; v < height; v++) out.add(origin.relative(right, u).above(v));
        }
        return out;
    }

    /**
     * 画面を構成するブロックの 1 つが壊れるときに呼ぶ（26 では、ブロックはもう替わっている）。この画面のセッションを捨て、残りのブロックを初期化する。
     * 初期化したブロックは何も映さず、{@link #draw(Level, BlockPos...)} の命令が来るまで画面にならない。
     */
    void onScreenBlockBreaking() {
        if (level == null || level.isClientSide) return;
        for (EnderScreenBlockEntity part : discardScreen()) if (part != this) part.reset();
    }

    /** この画面のセッションを捨て、画面を作っていたブロックを返す。描いていないブロックも、ID を替える前などに作ったページを残さない。 */
    private List<EnderScreenBlockEntity> discardScreen() {
        List<EnderScreenBlockEntity> parts = parts();
        for (EnderScreenBlockEntity part : parts) if (part.isMaster() || !part.drawn) part.discardSession();
        return parts;
    }

    /** この画面を作っているブロック（自分も）。データの上だけで同じ場所を指す、ほかの画面のブロックは入れない。 */
    private List<EnderScreenBlockEntity> parts() {
        List<EnderScreenBlockEntity> out = new ArrayList<>();
        for (BlockPos pos : screenBlocks()) {
            if (pos.equals(worldPosition)) out.add(this); // 26 では、壊れるときにはもうワールドから引けない
            else if (level.getBlockEntity(pos) instanceof EnderScreenBlockEntity be && isSameScreen(be)) out.add(be);
        }
        return out;
    }

    private boolean isSameScreen(EnderScreenBlockEntity other) {
        return drawn && other.drawn && other.getType() == getType() && other.facing == facing && other.width == width && other.height == height
                && other.getScreenMasterPos().equals(getScreenMasterPos());
    }

    /**
     * 動いているワールドへ、ほかの画面のデータが読み込まれた（コピー・構造物・データつきのアイテム）。全部のブロックが置かれてから確かめるので、この tick の
     * 後に回す。そろっていれば、チャンクを読み込んだときと同じに映す。欠けていれば、あるブロックをそれぞれ 1×1 の画面にする。
     */
    private void checkLater() {
        MinecraftServer server = level.getServer();
        if (unchecked || server == null) return;
        unchecked = true;
        server.tell(new TickTask(server.getTickCount(), () -> {
            if (!unchecked || isRemoved()) return;
            List<EnderScreenBlockEntity> parts = parts();
            for (EnderScreenBlockEntity part : parts) part.unchecked = false; // 1 枚の画面は 1 度だけ確かめる
            if (!drawn) return;
            if (parts.size() == width * height) EnderFrameAPI.get().surfaceLoaded(parts.get(0)); // 初めは左下
            else for (EnderScreenBlockEntity part : parts) part.apply(part.worldPosition, 1, 1);
        }));
    }

    /**
     * {@code starts} の位置（と、そこから平面でつながるブロック）の画面を組み直す。サーバー側で呼ぶ。
     * 同じ画面に含まれる開始位置は 1 回しか処理しない。
     */
    public static void draw(Level level, BlockPos... starts) {
        if (level == null || level.isClientSide) return;
        Set<BlockPos> done = new HashSet<>();
        for (BlockPos start : starts) {
            if (done.contains(start)) continue;
            if (!(screenAt(level, start, null) instanceof EnderScreenBlockEntity first)) continue;
            List<EnderScreenBlockEntity> members = collect(level, first);
            for (EnderScreenBlockEntity m : members) done.add(m.worldPosition);
            form(members);
        }
    }

    private static EnderScreenBlockEntity screenAt(Level level, BlockPos pos, EnderScreenBlockEntity like) {
        if (!level.hasChunkAt(pos)) return null;
        if (!(level.getBlockState(pos).getBlock() instanceof EnderScreenBlock)) return null;
        if (!(level.getBlockEntity(pos) instanceof EnderScreenBlockEntity be)) return null;
        if (like != null && (be.getType() != like.getType() || be.facing != like.facing)) return null;
        return be;
    }

    /** {@code start} から、同じ種類・同じ向きで平面につながるブロックを集める（上限あり）。 */
    private static List<EnderScreenBlockEntity> collect(Level level, EnderScreenBlockEntity start) {
        List<EnderScreenBlockEntity> members = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        Deque<EnderScreenBlockEntity> queue = new ArrayDeque<>();
        seen.add(start.worldPosition);
        queue.add(start);
        while (!queue.isEmpty() && members.size() <= MAX_SIZE * MAX_SIZE) {
            EnderScreenBlockEntity current = queue.poll();
            members.add(current);
            for (BlockPos next : current.neighborsInPlane()) {
                if (!seen.add(next)) continue;
                EnderScreenBlockEntity be = screenAt(level, next, start);
                if (be != null) queue.add(be);
            }
        }
        return members;
    }

    /** 欠けのない長方形なら 1 枚の画面に、そうでなければ各ブロックを 1×1 にする。 */
    private static void form(List<EnderScreenBlockEntity> members) {
        EnderScreenBlockEntity first = members.get(0);
        Direction right = first.facing.getCounterClockWise();
        int minU = Integer.MAX_VALUE, maxU = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (EnderScreenBlockEntity m : members) {
            int u = m.worldPosition.getX() * right.getStepX() + m.worldPosition.getZ() * right.getStepZ();
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
            minY = Math.min(minY, m.worldPosition.getY());
            maxY = Math.max(maxY, m.worldPosition.getY());
        }
        int w = maxU - minU + 1;
        int h = maxY - minY + 1;
        boolean rectangle = w <= MAX_SIZE && h <= MAX_SIZE && members.size() == w * h;

        if (!rectangle) {
            for (EnderScreenBlockEntity m : members) m.apply(m.worldPosition, 1, 1);
            return;
        }
        BlockPos master = null;
        for (EnderScreenBlockEntity m : members) {
            int u = m.worldPosition.getX() * right.getStepX() + m.worldPosition.getZ() * right.getStepZ();
            if (u == minU && m.worldPosition.getY() == minY) master = m.worldPosition;
        }
        for (EnderScreenBlockEntity m : members) m.apply(master, w, h);
    }

    /** 映しているセッションと閲覧者を、今の形に合わせる（master でなくなっていれば、見ていたプレイヤーから外す）。 */
    private void refreshSurface() {
        if (level != null && !level.isClientSide) EnderFrameAPI.get().refreshSurface(this);
    }

    /** 初期化する。何も映さず、入力も受けず、画面のセッションも持たない。{@link #apply} で再び画面になる。 */
    private void reset() {
        drawn = false;
        masterPos = null;
        width = 1;
        height = 1;
        savedState = null;
        liveState = null;
        unchecked = false;
        markChangedAndSync();
    }

    /** 画面のセッションを捨てる（状態の値も、見ていたプレイヤーのセッションも）。再び描くときは最初から作り直す。ほかの画面も映しているページは閉じない。 */
    private void discardSession() {
        savedState = null;
        liveState = null;
        if (level == null || level.isClientSide) return;
        UIState page = getTemplateId() == null ? EnderFrameAPI.get().findState(getSessionId()) : null;
        if (page != null && !EnderFrameAPI.get().isShownElsewhere(this)) page.close();
        EnderFrameAPI.get().discardSurface(this);
    }

    private void apply(BlockPos master, int w, int h) {
        boolean wasMaster = isMaster();
        drawn = true;
        masterPos = master;
        width = w;
        height = h;
        unchecked = false;
        markChangedAndSync();
        if (wasMaster && !isMaster()) refreshSurface();
        if (isMaster()) {
            onScreenFormed(w, h);
            refreshSurface(); // 大きさが変わったので、テンプレートの面を見ているプレイヤーのセッションを作り直させる
        }
    }

    private void markChangedAndSync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    /**
     * この画面のセッションを捨て、構成する全ブロックを初期化する（{@link #draw} 前の状態に戻す）。
     */
    public void clearScreen() {
        if (level == null || level.isClientSide) return;
        for (EnderScreenBlockEntity part : discardScreen()) {
            part.customSessionId = null;
            part.customTemplateId = null;
            part.datapackUiId = null;
            part.uiWidth = 0;
            part.uiHeight = 0;
            part.reset();
        }
    }

    // ------------------------------------------------------------------
    // 保存・同期
    // ------------------------------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("Facing", facing.getName());
        ScreenPart.at(worldPosition, getScreenMasterPos(), facing, width, height).save(tag);
        tag.putBoolean("Drawn", drawn);
        if (customSessionId != null && !customSessionId.isEmpty()) tag.putString("CustomSession", customSessionId);
        if (customTemplateId != null && !customTemplateId.isEmpty()) tag.putString("CustomTemplate", customTemplateId);
        if (datapackUiId != null && !datapackUiId.isEmpty()) tag.putString("DatapackUi", datapackUiId);
        if (uiWidth > 0) tag.putInt("UiW", uiWidth);
        if (uiHeight > 0) tag.putInt("UiH", uiHeight);
        if (isMaster() && getTemplateId() != null) {
            // 閉じた状態は空になるので、中身のある最後の保存を残す
            CompoundTag live = liveState != null ? liveState.toCompoundTag() : null;
            if (live != null && !live.isEmpty()) {
                savedState = live;
                savedTemplate = liveState.templateId();
            }
            if (savedState != null) {
                tag.put("State", savedState);
                if (savedTemplate != null) tag.putString("StateTemplate", savedTemplate);
            }
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        Direction d = Direction.byName(tag.getString("Facing"));
        facing = d != null && !d.getAxis().isVertical() ? d : Direction.NORTH;
        drawn = tag.getBoolean("Drawn");
        ScreenPart part = drawn ? ScreenPart.load(tag, worldPosition, facing) : ScreenPart.ALONE;
        masterPos = part.master(worldPosition, facing);
        width = part.width();
        height = part.height();
        customSessionId = tag.contains("CustomSession") ? tag.getString("CustomSession") : null;
        customTemplateId = tag.contains("CustomTemplate") ? tag.getString("CustomTemplate") : null;
        datapackUiId = tag.contains("DatapackUi") ? tag.getString("DatapackUi") : null;
        uiWidth = tag.getInt("UiW");
        uiHeight = tag.getInt("UiH");
        savedState = tag.contains("State", 10) ? tag.getCompound("State") : null;
        savedTemplate = tag.contains("StateTemplate") ? tag.getString("StateTemplate") : null;
        if (level != null && !level.isClientSide) checkLater();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveWithoutMetadata(registries);
        tag.remove("State"); // 状態はパケットで届く。ブロック更新には載せない
        tag.remove("StateTemplate");
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
