package com.nishiyu.enderframelib.client;


import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.nishiyu.enderframelib.api.client.BlockScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 場面の中身と描き方。ほかの MOD には {@link BlockScene} として渡す。 */
public class WebSceneContext implements BlockScene {

    /** 開いているセッションの場面（無ければ作る）。セッションが閉じていれば、どこにも描かれない場面を返す。 */
    public static WebSceneContext getOrCreate(String sessionId, String sceneId) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return new WebSceneContext();
        return session.scenes().computeIfAbsent(stripSceneSuffix(sceneId), k -> new WebSceneContext(session::touch));
    }

    public static WebSceneContext get(String sessionId, String sceneId) {
        if (sessionId == null || sceneId == null) return null;
        SessionContext session = ClientWebManager.getSession(sessionId);
        return session != null ? session.scenes().get(stripSceneSuffix(sceneId)) : null;
    }

    private static String stripSceneSuffix(String id) {
        return (id != null && id.endsWith("_scene")) ? id.substring(0, id.length() - 6) : id;
    }

    /** 場面を変えた回数（Java の口と操作で変えるたびに増える。セッションの論理の側が見て、ビューに描き直させる。M6f-7F）。 */
    private final java.util.concurrent.atomic.AtomicLong changes = new java.util.concurrent.atomic.AtomicLong();
    /** 変えたことを、映している頁に知らせる（休んでいる頁は、知らせが無ければ変更を見に来ない。EF3-1）。 */
    private final Runnable onChange;

    WebSceneContext() { this(() -> { }); }

    private WebSceneContext(Runnable onChange) { this.onChange = onChange; }

    private void changed() {
        changes.incrementAndGet();
        onChange.run();
    }

    private final Map<BlockPos, BlockState> blocks = new ConcurrentHashMap<>();
    private final Map<BlockPos, Integer> highlights = new ConcurrentHashMap<>();
    private final Map<BlockPos, String> labels = new ConcurrentHashMap<>();

    private float rotationX = 25.0f;
    private float rotationY = -45.0f;
    private float zoom = 1.0f;
    private float panX = 0.0f;
    private float panY = 0.0f;
    private int maxVisibleY = Integer.MAX_VALUE;
    private boolean autoRotate = false;
    private final float autoRotateSpeed = 20.0f;
    private String lastParsedSpec = "";

    @Override
    public WebSceneContext clear() {
        changed();
        blocks.clear();
        highlights.clear();
        labels.clear();
        lastParsedSpec = "";
        return this;
    }

    @Override
    public WebSceneContext setBlock(int x, int y, int z, BlockState state) {
        changed();
        BlockPos pos = new BlockPos(x, y, z);
        if (state == null || state.isAir()) blocks.remove(pos);
        else blocks.put(pos, state);
        return this;
    }

    @Override
    public WebSceneContext setBlock(int x, int y, int z, String blockId) {
        changed();
        try {
            String cleanId = blockId.trim().toLowerCase(Locale.ROOT);
            Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(cleanId));
            BlockPos pos = new BlockPos(x, y, z);
            if (b != Blocks.AIR) {
                blocks.put(pos, b.defaultBlockState());
            } else {
                blocks.remove(pos);
            }
        } catch (Exception ignored) {}
        return this;
    }

    @Override
    public WebSceneContext fillBlocks(int x1, int y1, int z1, int x2, int y2, int z2, BlockState state) {
        changed();
        int minX = Math.min(x1, x2), maxX = Math.max(x1, x2);
        int minY = Math.min(y1, y2), maxY = Math.max(y1, y2);
        int minZ = Math.min(z1, z2), maxZ = Math.max(z1, z2);
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    setBlock(x, y, z, state);
                }
            }
        }
        return this;
    }

    @Override
    public WebSceneContext highlightBlock(int x, int y, int z, int argbColor) {
        changed();
        highlights.put(new BlockPos(x, y, z), argbColor);
        return this;
    }

    @Override
    public WebSceneContext clearHighlights() {
        changed();
        highlights.clear();
        return this;
    }

    @Override
    public WebSceneContext setBlockLabel(int x, int y, int z, String labelText) {
        changed();
        BlockPos pos = new BlockPos(x, y, z);
        if (labelText == null || labelText.isEmpty()) labels.remove(pos);
        else labels.put(pos, labelText);
        return this;
    }

    @Override
    public WebSceneContext setMaxVisibleY(int maxY) {
        changed();
        this.maxVisibleY = maxY;
        return this;
    }

    @Override
    public int getMaxVisibleY() {
        return maxVisibleY;
    }

    @Override
    public WebSceneContext setRotation(float pitch, float yaw) {
        changed();
        this.rotationX = Math.clamp(pitch, -85.0f, 85.0f);
        this.rotationY = yaw;
        return this;
    }

    @Override
    public WebSceneContext addRotation(float deltaPitch, float deltaYaw) {
        changed();
        this.rotationX = Math.clamp(this.rotationX + deltaPitch, -85.0f, 85.0f);
        this.rotationY = (this.rotationY + deltaYaw) % 360.0f;
        return this;
    }

    @Override
    public WebSceneContext setZoom(float zoom) {
        changed();
        this.zoom = Math.clamp(zoom, 0.35f, 3.0f);
        return this;
    }

    @Override
    public WebSceneContext addZoom(float deltaZoom) {
        changed();
        this.zoom = Math.clamp(this.zoom + deltaZoom, 0.35f, 3.0f);
        return this;
    }

    @Override
    public WebSceneContext addPan(float dx, float dy) {
        changed();
        this.panX = Math.clamp(this.panX + dx, -80.0f, 80.0f);
        this.panY = Math.clamp(this.panY + dy, -60.0f, 60.0f);
        return this;
    }

    @Override
    public WebSceneContext resetCamera() {
        changed();
        this.rotationX = 25.0f;
        this.rotationY = -45.0f;
        this.zoom = 1.0f;
        this.panX = 0.0f;
        this.panY = 0.0f;
        return this;
    }

    @Override
    public WebSceneContext setAutoRotate(boolean enable) {
        changed();
        this.autoRotate = enable;
        return this;
    }

    /**
     * 要素の属性の写し（描き手の枠 {@code HostDrawSlot#attributes}。M6f-7F）から場面の指定を読む: {@code slice-y}（無ければ {@code data-slice-y}）・
     * {@code auto-rotate}・{@code data-blocks}。属性の名前と意味は MOD だけが知る（エンジンは読まない）。
     */
    /** 自動で回すかの属性の値（{@code auto-rotate}、無ければ {@code data-auto-rotate}。{@code slice-y} と同じく両方の綴りを読む）。 */
    static String autoRotateAttribute(String plain, String data) {
        return plain != null ? plain : data;
    }

    /** 要素の属性が自動で回す場面か（{@link #autoRotateAttribute} が {@code true}）。 */
    static boolean autoRotates(String plain, String data) {
        String v = autoRotateAttribute(plain, data);
        return v != null && "true".equalsIgnoreCase(v.trim());
    }

    /** 場面を変えた回数（{@link LiveHostContent} が見る）。 */
    long changes() {
        return changes.get();
    }

    /** 要素の属性の写し {@code attributes}（描き手の枠の属性。名前は小文字）から、輪切り・自動の回転・ブロックの指定を読む。 */
    public void syncFromHtmlAttributes(Map<String, String> attributes) {
        if (attributes == null) return;
        String slice = attributes.get("slice-y") != null ? attributes.get("slice-y") : attributes.get("data-slice-y");
        if (slice != null) {
            try {
                this.maxVisibleY = Integer.parseInt(slice.trim());
            } catch (NumberFormatException ignored) {
                this.maxVisibleY = Integer.MAX_VALUE;
            }
        }
        String rotate = autoRotateAttribute(attributes.get("auto-rotate"), attributes.get("data-auto-rotate"));
        if (rotate != null) {
            this.autoRotate = "true".equalsIgnoreCase(rotate.trim());
        }
        String spec = attributes.get("data-blocks");
        if (spec != null && !spec.isEmpty() && !spec.equals(lastParsedSpec)) {
            lastParsedSpec = spec;
            blocks.clear();
            for (String entry : spec.split(";")) {
                entry = entry.trim();
                if (entry.isEmpty()) continue;
                int colon = entry.indexOf(':');
                if (colon > 0) {
                    String[] coords = entry.substring(0, colon).split(",");
                    String blockId = entry.substring(colon + 1).trim();
                    if (coords.length >= 3) {
                        try {
                            int x = Integer.parseInt(coords[0].trim());
                            int y = Integer.parseInt(coords[1].trim());
                            int z = Integer.parseInt(coords[2].trim());
                            setBlock(x, y, z, blockId);
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }
        }
    }

    /**
     * 箱（左上が原点の {@code w × h} CSS px）へ、ブロックの構造を描く。描く先は要素の描き手のテクスチャ
     * （{@code McContent}。M6f-7F）で、箱の外は描かれない。不透明度と角丸はコアが貼るときに掛ける。
     */
    public void render(Map<String, String> attributes, PoseStack poseStack, MultiBufferSource buffer, float w, float h) {
        syncFromHtmlAttributes(attributes);
        if (blocks.isEmpty()) return;

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        int visibleCount = 0;
        for (BlockPos pos : blocks.keySet()) {
            if (pos.getY() > maxVisibleY) continue;
            minX = Math.min(minX, pos.getX()); maxX = Math.max(maxX, pos.getX());
            minY = Math.min(minY, pos.getY()); maxY = Math.max(maxY, pos.getY());
            minZ = Math.min(minZ, pos.getZ()); maxZ = Math.max(maxZ, pos.getZ());
            visibleCount++;
        }
        if (visibleCount == 0) return;

        float sizeX = (maxX - minX + 1), sizeY = (maxY - minY + 1), sizeZ = (maxZ - minZ + 1);
        float maxSpan = Math.max(2.0f, Math.max(sizeX, Math.max(sizeY, sizeZ)));
        float centerX = minX + sizeX * 0.5f, centerY = minY + sizeY * 0.5f, centerZ = minZ + sizeZ * 0.5f;
        this.panX = Math.clamp(this.panX, -w * 0.42f, w * 0.42f);
        this.panY = Math.clamp(this.panY, -h * 0.42f, h * 0.42f);
        float baseScale = (Math.min(w, h) * 0.52f / maxSpan) * this.zoom;
        float currentYaw = this.rotationY;
        if (this.autoRotate) currentYaw += (net.minecraft.Util.getMillis() % 36000L) / 1000.0f * autoRotateSpeed;

        Minecraft mc = Minecraft.getInstance();
        BlockRenderDispatcher blockRenderer = mc.getBlockRenderer();
        Font font = mc.font;
        poseStack.pushPose();
        try {
            poseStack.translate(w * 0.5f + this.panX, h * 0.5f + this.panY, 100f);
            poseStack.scale(baseScale, -baseScale, baseScale);
            poseStack.mulPose(Axis.XP.rotationDegrees(this.rotationX));
            poseStack.mulPose(Axis.YP.rotationDegrees(currentYaw));
            poseStack.translate(-centerX, -centerY, -centerZ);

            for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
                BlockPos pos = entry.getKey();
                if (pos.getY() > maxVisibleY) continue;
                BlockState state = entry.getValue();
                if (state.getRenderShape() == RenderShape.INVISIBLE) continue;
                poseStack.pushPose();
                poseStack.translate(pos.getX(), pos.getY(), pos.getZ());
                try {
                    blockRenderer.renderSingleBlock(state, poseStack, buffer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                            ModelData.EMPTY, null);
                } catch (Exception ignored) {
                    // 描けないブロック（特殊なモデルなど）は飛ばす
                }
                poseStack.popPose();
            }

            if (!highlights.isEmpty()) {
                VertexConsumer lineBuilder = buffer.getBuffer(RenderType.gui());
                for (Map.Entry<BlockPos, Integer> hl : highlights.entrySet()) {
                    if (hl.getKey().getY() > maxVisibleY) continue;
                    drawHighlightBox(poseStack, lineBuilder, hl.getKey(), hl.getValue(), 1f);
                }
            }

            for (Map.Entry<BlockPos, String> lbl : labels.entrySet()) {
                BlockPos pos = lbl.getKey();
                String text = lbl.getValue();
                if (pos.getY() > maxVisibleY || text == null || text.isEmpty()) continue;
                poseStack.pushPose();
                poseStack.translate(pos.getX() + 0.5f, pos.getY() + 1.25f, pos.getZ() + 0.5f);
                poseStack.mulPose(Axis.YP.rotationDegrees(-currentYaw));
                poseStack.mulPose(Axis.XP.rotationDegrees(-this.rotationX));
                poseStack.scale(0.025f, -0.025f, 0.025f);
                font.drawInBatch(text, -font.width(text) / 2.0f, 0, 0xFFFFFFFF, true, poseStack.last().pose(), buffer,
                        Font.DisplayMode.NORMAL, 0x88000000, LightTexture.FULL_BRIGHT);
                poseStack.popPose();
            }
            if (buffer instanceof MultiBufferSource.BufferSource bs) bs.endBatch();
        } finally {
            poseStack.popPose();
        }
    }

    private static void drawHighlightBox(PoseStack poseStack, VertexConsumer builder, BlockPos pos, int color, float opacity) {
        float a = ((color >>> 24) & 0xFF) / 255.0f * opacity;
        if (a <= 0.01f) a = 0.45f * opacity;
        float r = ((color >>> 16) & 0xFF) / 255.0f;
        float g = ((color >>> 8) & 0xFF) / 255.0f;
        float b = (color & 0xFF) / 255.0f;

        float minX = pos.getX() - 0.02f, minY = pos.getY() - 0.02f, minZ = pos.getZ() - 0.02f;
        float maxX = pos.getX() + 1.02f, maxY = pos.getY() + 1.02f, maxZ = pos.getZ() + 1.02f;
        Matrix4f m = poseStack.last().pose();

        builder.addVertex(m, minX, maxY, minZ).setColor(r, g, b, a);
        builder.addVertex(m, minX, maxY, maxZ).setColor(r, g, b, a);
        builder.addVertex(m, maxX, maxY, maxZ).setColor(r, g, b, a);
        builder.addVertex(m, maxX, maxY, minZ).setColor(r, g, b, a);

        builder.addVertex(m, minX, minY, maxZ).setColor(r, g, b, a);
        builder.addVertex(m, minX, maxY, maxZ).setColor(r, g, b, a);
        builder.addVertex(m, maxX, maxY, maxZ).setColor(r, g, b, a);
        builder.addVertex(m, maxX, minY, maxZ).setColor(r, g, b, a);

        builder.addVertex(m, maxX, minY, minZ).setColor(r, g, b, a);
        builder.addVertex(m, maxX, maxY, minZ).setColor(r, g, b, a);
        builder.addVertex(m, minX, maxY, minZ).setColor(r, g, b, a);
        builder.addVertex(m, minX, minY, minZ).setColor(r, g, b, a);
    }
}