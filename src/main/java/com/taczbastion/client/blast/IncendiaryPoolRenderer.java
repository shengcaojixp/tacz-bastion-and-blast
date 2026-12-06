package com.taczbastion.client.blast;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.blast.IncendiaryPoolEntity;
import com.taczbastion.blast.TacticalFireBlock;
import com.taczbastion.client.TaskLightSpotlightRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 燃烧池 / 铝热剂 / 白磷地面焦痕与回退动态火焰渲染器（P0-1/P0-2/ShadowPass 完整修复版）：
 * - Shadow Pass 保护：Oculus/Iris 阴影遍直接跳过，避免焦痕与虚拟火焰写入彩色阴影贴图；
 * - 升级至 NEW_ENTITY + RENDERTYPE_ENTITY_TRANSLUCENT_SHADER：焦痕带 POLYGON_OFFSET_LAYERING 与朝上法线，
 *   缩小至 half=0.54 杜绝相邻网格叠加闪烁，全寿命平滑渐退不随火焰闪烁；
 * - 严格两趟分批渲染（先完成全部焦痕提交，再获取火焰 BufferBuilder 绘制虚拟火焰，彻底根除原版 BufferSource 串批 bug），
 *   虚拟火焰开关服从服务端同步的 entity.isNoBlockFire() 且 sortOnUpload=true 修正交叉面片混色顺序。
 */
public class IncendiaryPoolRenderer extends EntityRenderer<IncendiaryPoolEntity> {
    private static final ResourceLocation TEX_SCORCH =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "textures/effect/incendiary_scorch.png");
    private static final ResourceLocation TEX_CORROSIVE =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "textures/effect/corrosive_puddle.png");
    private static final ResourceLocation TEX_FIRE_OIL =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/fire_0.png");
    private static final ResourceLocation TEX_FIRE_THERMITE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/fire_1.png");
    private static final ResourceLocation TEX_FIRE_WP =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/fire_0.png");

    private static final RenderType SCORCH_RENDER_TYPE = PoolRenderTypes.createScorchType(TEX_SCORCH);
    private static final RenderType CORROSIVE_RENDER_TYPE = PoolRenderTypes.createScorchType(TEX_CORROSIVE);
    private static final RenderType FLAME_OIL_TYPE = PoolRenderTypes.createFlameStripType(TEX_FIRE_OIL);
    private static final RenderType FLAME_THERMITE_TYPE = PoolRenderTypes.createFlameStripType(TEX_FIRE_THERMITE);
    private static final RenderType FLAME_WP_TYPE = PoolRenderTypes.createFlameStripType(TEX_FIRE_WP);

    private static final Map<Integer, SurfaceGridCache> SURFACE_CACHE = new HashMap<>();
    private static final BlockPos.MutableBlockPos CURSOR_POS = new BlockPos.MutableBlockPos();
    private static final BlockPos.MutableBlockPos BELOW_POS = new BlockPos.MutableBlockPos();

    private final List<VirtualFlameSpot> pendingFlames = new ArrayList<>(64);

    public static void clearSurfaceCache() {
        SURFACE_CACHE.clear();
    }

    public IncendiaryPoolRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(IncendiaryPoolEntity entity) {
        return TEX_SCORCH;
    }

    @Override
    public boolean shouldRender(IncendiaryPoolEntity entity, Frustum camera, double camX, double camY, double camZ) {
        if (entity.distanceToSqr(camX, camY, camZ) > 135.0D * 135.0D) {
            return false;
        }
        double r = Math.max(4.0D, entity.getRadius()) + 2.5D;
        AABB box = new AABB(
                entity.getX() - r, entity.getY() - 4.0D, entity.getZ() - r,
                entity.getX() + r, entity.getY() + 4.0D, entity.getZ() + r
        );
        return camera.isVisible(box);
    }

    @Override
    public void render(
            IncendiaryPoolEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        if (TaskLightSpotlightRenderer.isOculusRenderingShadowPass()) {
            return;
        }
        float intensity = entity.getCurrentIntensity(partialTick);
        if (intensity <= 0.02F) {
            return;
        }

        Level level = entity.level();
        float radius = entity.getCurrentRadius(partialTick);
        boolean isCorrosive = entity.isCorrosive();
        int variant = entity.getFireVariant();
        boolean isThermite = !isCorrosive && variant == TacticalFireBlock.VARIANT_THERMITE;
        boolean isWp = !isCorrosive && variant == TacticalFireBlock.VARIANT_WP;
        boolean renderVirtualFlames = !isCorrosive && entity.isNoBlockFire();
        int syncedTicks = Math.round(entity.getSyncedAge(partialTick));

        double ex = Mth.lerp(partialTick, entity.xOld, entity.getX());
        double ey = Mth.lerp(partialTick, entity.yOld, entity.getY());
        double ez = Mth.lerp(partialTick, entity.zOld, entity.getZ());
        int baseY = Mth.floor(ey);

        float pulse = 0.88F + 0.12F * Mth.sin((entity.getSyncedAge(partialTick)) * (isThermite ? 0.50F : 0.28F));
        Matrix4f mat = poseStack.last().pose();
        Matrix3f normalMat = poseStack.last().normal();

        this.pendingFlames.clear();

        long gameTime = level.getGameTime();
        SurfaceGridCache gridCache = getOrRefreshSurfaceCache(entity.getId(), baseY, gameTime);

        // 第一趟：独立获取并完整绘制所有焦痕/腐蚀液池四边形（严禁与火焰 BufferBuilder 同时存活！）
        VertexConsumer scorchVc = bufferSource.getBuffer(isCorrosive ? CORROSIVE_RENDER_TYPE : SCORCH_RENDER_TYPE);

        if (isWp) {
            int spots = 7 + (Math.abs(entity.getId()) % 3);
            long seed = entity.getId() * 0x9E3779B97F4A7C15L;
            for (int i = 0; i < spots; i++) {
                double angle = (i / (double) spots) * Math.PI * 2.0D + ((seed ^ (i * 97L)) & 31) * 0.03D;
                double dist = (0.30D + (((seed >>> (i * 3)) & 15) / 15.0D) * 0.80D) * radius;
                double wx = ex + Math.cos(angle) * dist;
                double wz = ez + Math.sin(angle) * dist;
                int bx = Mth.floor(wx);
                int bz = Mth.floor(wz);
                int surfY = getCachedSurfaceY(level, gridCache, bx, baseY, bz);
                if (surfY == Integer.MIN_VALUE) {
                    continue;
                }
                float rx = (float) (wx - ex);
                float ry = (float) (surfY - ey) + 0.018F;
                float rz = (float) (wz - ez);
                float half = 0.54F + (((seed >>> (i * 4)) & 7) / 7.0F) * 0.16F;
                float a = Mth.clamp(0.36F * intensity * pulse, 0.0F, 0.38F);
                drawScorchQuad(scorchVc, mat, normalMat, rx, ry, rz, half, 0.88F, 0.86F, 0.84F, a, packedLight);
                if (renderVirtualFlames) {
                    this.pendingFlames.add(new VirtualFlameSpot(rx, ry, rz, 0.48F, 0.95F * intensity, i * 3));
                }
            }
        } else {
            float effectiveRadius = isThermite ? Math.max(1.4F, radius * 0.64F) : radius * 0.94F;
            int rCeil = Mth.ceil(effectiveRadius);
            int cx = Mth.floor(ex);
            int cz = Mth.floor(ez);

            for (int dx = -rCeil; dx <= rCeil; dx++) {
                for (int dz = -rCeil; dz <= rCeil; dz++) {
                    int bx = cx + dx;
                    int bz = cz + dz;
                    double wx = bx + 0.5D;
                    double wz = bz + 0.5D;
                    double offX = wx - ex;
                    double offZ = wz - ez;
                    double dist = Math.sqrt(offX * offX + offZ * offZ);

                    double ang = Math.atan2(offZ, offX);
                    double edgeJitter = isThermite
                            ? (0.90D + 0.14D * Math.sin(ang * 3.0D + entity.getId()))
                            : (0.82D + 0.22D * Math.sin(ang * 3.0D + entity.getId()) + 0.12D * Math.cos(ang * 5.0D - entity.getId()));
                    double maxEdge = effectiveRadius * edgeJitter;
                    if (dist > maxEdge) {
                        continue;
                    }

                    // 存活期间持续平滑显示焦痕（requireActiveFire=false），避免随单个火格闪烁
                    int surfY = getCachedSurfaceY(level, gridCache, bx, baseY, bz);
                    if (surfY == Integer.MIN_VALUE) {
                        continue;
                    }

                    float radial = 1.0F - Mth.clamp((float) (dist / Math.max(0.5D, maxEdge)), 0.0F, 1.0F);
                    float rx = (float) offX;
                    float ry = (float) (surfY - ey) + 0.018F + ((bx ^ bz) & 1) * 0.002F;
                    float rz = (float) offZ;
                    // 收紧至 0.54F 杜绝相邻格重叠加深形成深色棋盘网格
                    float half = 0.54F;

                    float rCol;
                    float gCol;
                    float bCol;
                    float alpha;
                    int light = packedLight;
                    if (isCorrosive) {
                        rCol = 0.95F;
                        gCol = 0.92F;
                        bCol = 0.72F;
                        alpha = Mth.clamp((0.36F + 0.32F * radial) * intensity * pulse, 0.0F, 0.68F);
                    } else if (isThermite) {
                        rCol = Mth.lerp(radial, 0.78F, 1.00F);
                        gCol = Mth.lerp(radial, 0.68F, 0.86F);
                        bCol = Mth.lerp(radial, 0.60F, 0.66F);
                        alpha = Mth.clamp((0.20F + 0.22F * radial) * intensity * pulse, 0.0F, 0.42F);
                        if (radial > 0.55F) {
                            light = 0xF000F0;
                        }
                    } else {
                        rCol = Mth.lerp(radial, 0.76F, 0.96F);
                        gCol = Mth.lerp(radial, 0.70F, 0.86F);
                        bCol = Mth.lerp(radial, 0.66F, 0.78F);
                        alpha = Mth.clamp((0.18F + 0.22F * radial) * intensity * pulse, 0.0F, 0.40F);
                    }

                    drawScorchQuad(scorchVc, mat, normalMat, rx, ry, rz, half, rCol, gCol, bCol, alpha, light);

                    if (renderVirtualFlames && (radial > 0.16F || ((bx + bz) & 1) == 0)) {
                        float flameH = (isThermite ? 0.72F : 1.05F) * (0.55F + 0.45F * radial) * (0.45F + 0.55F * intensity);
                        float flameW = isThermite ? 0.44F : 0.50F;
                        this.pendingFlames.add(new VirtualFlameSpot(rx, ry, rz, flameW, flameH, (bx * 31 + bz * 17) & 15));
                    }
                }
            }
        }

        // 第二趟：焦痕批次彻底结束后再获取火焰 BufferBuilder 绘制虚拟火焰（仅 NONE 模式触发）
        if (renderVirtualFlames && !this.pendingFlames.isEmpty()) {
            RenderType flameType = isWp ? FLAME_WP_TYPE : (isThermite ? FLAME_THERMITE_TYPE : FLAME_OIL_TYPE);
            VertexConsumer flameVc = bufferSource.getBuffer(flameType);
            float rTint = 1.0F;
            float gTint = isWp ? 0.98F : (isThermite ? 0.96F : 1.0F);
            float bTint = isWp ? 0.92F : (isThermite ? 0.82F : 1.0F);
            for (int i = 0, n = this.pendingFlames.size(); i < n; i++) {
                VirtualFlameSpot f = this.pendingFlames.get(i);
                drawCrossedFlame(flameVc, mat, normalMat, f.rx, f.ry, f.rz, f.halfW, f.height,
                        syncedTicks, f.frameOffset, rTint, gTint, bTint);
            }
            this.pendingFlames.clear();
        }
    }

    private static SurfaceGridCache getOrRefreshSurfaceCache(int entityId, int baseY, long gameTime) {
        if (SURFACE_CACHE.size() > 64) {
            Iterator<Map.Entry<Integer, SurfaceGridCache>> it = SURFACE_CACHE.entrySet().iterator();
            while (it.hasNext()) {
                SurfaceGridCache entry = it.next().getValue();
                if (gameTime < entry.lastRefreshGameTime || (gameTime - entry.lastRefreshGameTime) > 200L) {
                    it.remove();
                }
            }
            if (SURFACE_CACHE.size() > 64) {
                SURFACE_CACHE.clear();
            }
        }
        SurfaceGridCache cache = SURFACE_CACHE.computeIfAbsent(entityId, k -> new SurfaceGridCache());
        if (cache.cellY.isEmpty()
                || cache.baseY != baseY
                || gameTime < cache.lastRefreshGameTime
                || (gameTime - cache.lastRefreshGameTime) >= 10L) {
            cache.cellY.clear();
            cache.baseY = baseY;
            cache.lastRefreshGameTime = gameTime;
        }
        return cache;
    }

    private static int getCachedSurfaceY(Level level, SurfaceGridCache cache, int bx, int baseY, int bz) {
        long key = BlockPos.asLong(bx, 0, bz);
        Integer cached = cache.cellY.get(key);
        if (cached != null) {
            return cached;
        }
        int computed = findSurfaceY(level, bx, baseY, bz, false);
        cache.cellY.put(key, computed);
        return computed;
    }

    private static int findSurfaceY(Level level, int bx, int baseY, int bz, boolean requireActiveFire) {
        for (int dy = 2; dy >= -3; dy--) {
            int y = baseY + dy;
            CURSOR_POS.set(bx, y, bz);
            BlockState state = level.getBlockState(CURSOR_POS);
            if (!state.getFluidState().isEmpty()) {
                continue;
            }
            boolean hasFire = state.getBlock() instanceof BaseFireBlock || state.getBlock() instanceof TacticalFireBlock;
            if (requireActiveFire && !hasFire) {
                continue;
            }
            boolean open = hasFire || state.isAir() || state.canBeReplaced();
            if (!open) {
                continue;
            }
            BELOW_POS.set(bx, y - 1, bz);
            BlockState belowState = level.getBlockState(BELOW_POS);
            if (belowState.getFluidState().isEmpty() && belowState.isFaceSturdy(level, BELOW_POS, Direction.UP)) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static final class SurfaceGridCache {
        long lastRefreshGameTime = Long.MIN_VALUE;
        int baseY = Integer.MIN_VALUE;
        final Map<Long, Integer> cellY = new HashMap<>();
    }

    private static void drawScorchQuad(
            VertexConsumer vc,
            Matrix4f mat,
            Matrix3f normalMat,
            float cx,
            float cy,
            float cz,
            float half,
            float r,
            float g,
            float b,
            float a,
            int light
    ) {
        vc.vertex(mat, cx - half, cy, cz - half).color(r, g, b, a).uv(0.0F, 0.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(mat, cx - half, cy, cz + half).color(r, g, b, a).uv(0.0F, 1.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(mat, cx + half, cy, cz + half).color(r, g, b, a).uv(1.0F, 1.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(mat, cx + half, cy, cz - half).color(r, g, b, a).uv(1.0F, 0.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
    }

    private static void drawCrossedFlame(
            VertexConsumer vc,
            Matrix4f mat,
            Matrix3f normalMat,
            float cx,
            float cy,
            float cz,
            float halfW,
            float height,
            int syncedTicks,
            int frameOffset,
            float rTint,
            float gTint,
            float bTint
    ) {
        int frame = ((syncedTicks / 2) + frameOffset) & 31;
        float v0 = frame / 32.0F;
        float v1 = (frame + 1) / 32.0F;
        float yTop = cy + height;
        int fullBright = 0xF000F0;
        float bOff = halfW * 0.22F;
        float tOff = halfW * 0.14F;

        emitFlameQuad(vc, mat, normalMat,
                cx - halfW, cy, cz + bOff, cx + halfW, cy, cz + bOff,
                cx + halfW, yTop, cz - tOff, cx - halfW, yTop, cz - tOff,
                v0, v1, rTint, gTint, bTint, fullBright, 0.0F, 0.38F, 0.92F);
        emitFlameQuad(vc, mat, normalMat,
                cx + halfW, cy, cz - bOff, cx - halfW, cy, cz - bOff,
                cx - halfW, yTop, cz + tOff, cx + halfW, yTop, cz + tOff,
                v0, v1, rTint, gTint, bTint, fullBright, 0.0F, 0.38F, -0.92F);
        emitFlameQuad(vc, mat, normalMat,
                cx + bOff, cy, cz - halfW, cx + bOff, cy, cz + halfW,
                cx - tOff, yTop, cz + halfW, cx - tOff, yTop, cz - halfW,
                v0, v1, rTint, gTint, bTint, fullBright, 0.92F, 0.38F, 0.0F);
        emitFlameQuad(vc, mat, normalMat,
                cx - bOff, cy, cz + halfW, cx - bOff, cy, cz - halfW,
                cx + tOff, yTop, cz - halfW, cx + tOff, yTop, cz + halfW,
                v0, v1, rTint, gTint, bTint, fullBright, -0.92F, 0.38F, 0.0F);
    }

    private static void emitFlameQuad(
            VertexConsumer vc,
            Matrix4f mat,
            Matrix3f normalMat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float v0, float v1,
            float r, float g, float b,
            int light,
            float nx, float ny, float nz
    ) {
        vc.vertex(mat, x0, y0, z0).color(r, g, b, 1.0F).uv(0.0F, v1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normalMat, nx, ny, nz).endVertex();
        vc.vertex(mat, x3, y3, z3).color(r, g, b, 1.0F).uv(0.0F, v0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normalMat, nx, ny, nz).endVertex();
        vc.vertex(mat, x2, y2, z2).color(r, g, b, 1.0F).uv(1.0F, v0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normalMat, nx, ny, nz).endVertex();
        vc.vertex(mat, x1, y1, z1).color(r, g, b, 1.0F).uv(1.0F, v1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normalMat, nx, ny, nz).endVertex();
    }

    private record VirtualFlameSpot(float rx, float ry, float rz, float halfW, float height, int frameOffset) {
    }

    private static final class PoolRenderTypes extends RenderStateShard {
        private PoolRenderTypes() {
            super("tacz_bnb_pool_types", () -> {}, () -> {});
        }

        private static RenderType createScorchType(ResourceLocation texture) {
            RenderType.CompositeState state = RenderType.CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                    .setTextureState(new TextureStateShard(texture, true, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setLightmapState(LIGHTMAP)
                    .setOverlayState(OVERLAY)
                    .setLayeringState(POLYGON_OFFSET_LAYERING)
                    .createCompositeState(false);
            return RenderType.create(
                    "tacz_bnb_incendiary_scorch",
                    DefaultVertexFormat.NEW_ENTITY,
                    VertexFormat.Mode.QUADS,
                    1024,
                    false,
                    false,
                    state
            );
        }

        private static RenderType createFlameStripType(ResourceLocation texture) {
            RenderType.CompositeState state = RenderType.CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)
                    .setTextureState(new TextureStateShard(texture, false, false))
                    .setTransparencyState(NO_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_DEPTH_WRITE)
                    .setCullState(NO_CULL)
                    .setLightmapState(LIGHTMAP)
                    .setOverlayState(OVERLAY)
                    .createCompositeState(false);
            return RenderType.create(
                    "tacz_bnb_virtual_flame_" + texture.getPath(),
                    DefaultVertexFormat.NEW_ENTITY,
                    VertexFormat.Mode.QUADS,
                    1024,
                    false,
                    false,
                    state
            );
        }
    }
}
