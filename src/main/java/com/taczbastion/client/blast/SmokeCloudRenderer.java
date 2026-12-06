package com.taczbastion.client.blast;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.blast.GrenadeSpec;
import com.taczbastion.blast.TacticalSmokeCloudEntity;
import com.taczbastion.client.TaskLightSpotlightRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 3D 体积地形披覆战术烟幕渲染器（双管线光影兼容 + NEW_ENTITY 完整光照/雾效/丝滑渐隐版）：
 * - 弃用 1.20.1 中不采样光照且 alpha<0.1 硬裁切的 position_color_tex_lightmap，全面升级为
 *   RENDERTYPE_ENTITY_TRANSLUCENT_SHADER + DefaultVertexFormat.NEW_ENTITY，使夜间烟幕正常吃环境暗光、
 *   远端正常融入大气雾、末尾 2.5s 与近眼淡出全程丝滑透明无硬切；
 * - 双管线分流：
 *   - 原版无光影：在 Stage.AFTER_LEVEL 绘制（水面、粒子、原版白云、雨雪与 Fabulous 合成均已结束，彻底终结白云/水体透穿！）；
 *   - Oculus/Iris 光影：跳过 Shadow Pass，在 Stage.AFTER_PARTICLES 通过 BufferSource + SMOKE_TRANSLUCENT_TYPE 立即 endBatch，
 *     无缝接入 gbuffers_entities_translucent；
 * - 7×7 缓存高度场 + 双线性插值消除每帧千次方块查询与跨台阶弹跳；<3 格高度平滑贴地曲线彻底消除高空下落 9 格瞬移落地；
 * - 解耦 M34 白磷热升腾烟柱（entity.isWp()）与抗红外金属气溶胶（blocksThermal && !isWp）；世界空间球体交叠减片 + 38~105m 连续 smoothstep LOD 软淡出。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class SmokeCloudRenderer extends EntityRenderer<TacticalSmokeCloudEntity> {
    private static final ResourceLocation TEX_SMOKE_PUFF =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "textures/effect/tactical_smoke_puff.png");

    private static final RenderType SMOKE_TRANSLUCENT_TYPE = SmokeRenderTypes.createSmokeType(TEX_SMOKE_PUFF);

    private static final int MAX_PUFFS_PER_CLOUD = 112;
    private static final List<PuffDraw> PUFF_POOL = new ArrayList<>(256);
    private static final List<PuffDraw> ACTIVE_PUFFS = new ArrayList<>(256);
    private static final Map<Integer, HeightGridCache> HEIGHT_CACHE = new HashMap<>();
    private static final Set<Integer> ACTIVE_CLOUD_IDS = new HashSet<>();
    private static boolean smokeFilterApplied = false;

    public SmokeCloudRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    public static void clearHeightCache() {
        HEIGHT_CACHE.clear();
        ACTIVE_CLOUD_IDS.clear();
        smokeFilterApplied = false;
    }

    public static void resetFilterFlags() {
        smokeFilterApplied = false;
    }

    @Override
    public ResourceLocation getTextureLocation(TacticalSmokeCloudEntity entity) {
        return TEX_SMOKE_PUFF;
    }

    @Override
    public boolean shouldRender(TacticalSmokeCloudEntity entity, Frustum camera, double camX, double camY, double camZ) {
        return false;
    }

    @Override
    public void render(
            TacticalSmokeCloudEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        // 统一在 RenderLevelStageEvent 中按是否启用 Oculus/Iris 分流渲染
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        boolean oculus = TaskLightSpotlightRenderer.isOculusShaderActive();
        RenderLevelStageEvent.Stage targetStage = oculus
                ? RenderLevelStageEvent.Stage.AFTER_PARTICLES
                : RenderLevelStageEvent.Stage.AFTER_LEVEL;
        if (event.getStage() != targetStage) {
            return;
        }
        if (oculus && TaskLightSpotlightRenderer.isOculusRenderingShadowPass()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        Collection<TacticalSmokeCloudEntity> clouds = TacticalSmokeCloudEntity.getClientClouds(level);
        if (clouds.isEmpty()) {
            if (!HEIGHT_CACHE.isEmpty()) {
                HEIGHT_CACHE.clear();
            }
            return;
        }
        if (BlastClientEffects.isScreenFullyOccludedBySmokeVeil()) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        Frustum frustum = event.getFrustum();
        float partialTick = event.getPartialTick();

        ACTIVE_PUFFS.clear();
        ACTIVE_CLOUD_IDS.clear();
        int poolCursor = 0;
        BlockPos.MutableBlockPos scanPos = new BlockPos.MutableBlockPos();

        for (TacticalSmokeCloudEntity cloud : clouds) {
            if (cloud.isRemoved() || cloud.getGasProfile().isStealthInvisible()) {
                continue;
            }
            ACTIVE_CLOUD_IDS.add(cloud.getId());
            float opacity = cloud.getCurrentOpacity(partialTick);
            if (opacity <= 0.015F) {
                continue;
            }
            double distSqToCam = cloud.distanceToSqr(camPos.x, camPos.y, camPos.z);
            if (distSqToCam > 200.0D * 200.0D) {
                continue;
            }
            double maxR = Math.max(6.0D, cloud.getRadius()) + 9.0D;
            AABB expanded = new AABB(
                    cloud.getX() - maxR, cloud.getY() - 10.0D, cloud.getZ() - maxR,
                    cloud.getX() + maxR, cloud.getY() + maxR * 2.0D + 8.0D, cloud.getZ() + maxR
            );
            if (frustum != null && !frustum.isVisible(expanded)) {
                continue;
            }
            float overlapFactor = computeWorldOverlapFactor(cloud, clouds, partialTick);
            poolCursor = appendCloudPuffs(level, cloud, camPos, partialTick, opacity, distSqToCam, overlapFactor, scanPos, poolCursor);
        }

        // 清理已消散云团的高度场缓存，防止长局内存积累
        if (HEIGHT_CACHE.size() > ACTIVE_CLOUD_IDS.size()) {
            HEIGHT_CACHE.keySet().retainAll(ACTIVE_CLOUD_IDS);
        }

        if (ACTIVE_PUFFS.isEmpty()) {
            return;
        }

        // 全局由远及近排序
        ACTIVE_PUFFS.sort((a, b) -> Double.compare(b.distSq, a.distSq));

        Quaternionf camOri = camera.rotation();
        Vector3f camRight = new Vector3f(1.0F, 0.0F, 0.0F).rotate(camOri);
        Vector3f camUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(camOri);

        ensureTextureFilter(mc);

        if (oculus) {
            PoseStack poseStack = event.getPoseStack();
            Matrix4f viewMat = poseStack.last().pose();
            Matrix3f normalMat = poseStack.last().normal();
            MultiBufferSource.BufferSource src = mc.renderBuffers().bufferSource();
            VertexConsumer vc = src.getBuffer(SMOKE_TRANSLUCENT_TYPE);
            emitPuffs(vc, viewMat, normalMat, camRight, camUp);
            src.endBatch(SMOKE_TRANSLUCENT_TYPE);
            return;
        }

        // Forge 1.20.1 在 Stage.AFTER_LEVEL 中存在已知缺陷：event.getPoseStack() 传入的是投影 PoseStack 而非相机视图旋转矩阵！
        // 从 RenderSystem.getInverseViewRotationMatrix() 求逆恢复完全精确的相机视图旋转矩阵（含 roll / xRot / yRot+180）。
        Matrix3f normalMat = new Matrix3f(RenderSystem.getInverseViewRotationMatrix()).invert();
        Matrix4f viewMat = new Matrix4f().set(normalMat);

        // 原版无光影：在 AFTER_LEVEL 启用地形雾、光照贴图与覆盖层，使用 NEW_ENTITY + EntityTranslucent 着色器绘制
        float fogDist = Math.max(mc.gameRenderer.getRenderDistance(), 32.0F);
        boolean thickFog = level.effects().isFoggyAt(Mth.floor(camPos.x), Mth.floor(camPos.z))
                || mc.gui.getBossOverlay().shouldCreateWorldFog();
        FogRenderer.setupFog(camera, FogRenderer.FogMode.FOG_TERRAIN, fogDist, thickFog, partialTick);
        mc.gameRenderer.lightTexture().turnOnLightLayer();
        mc.gameRenderer.overlayTexture().setupOverlayColor();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.setShader(GameRenderer::getRendertypeEntityTranslucentShader);
        RenderSystem.setShaderTexture(0, TEX_SMOKE_PUFF);

        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        try {
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
            emitPuffs(buf, viewMat, normalMat, camRight, camUp);
            BufferUploader.drawWithShader(buf.end());
        } finally {
            if (buf.building()) {
                buf.discard();
            }
            RenderSystem.setShaderTexture(0, 0);
            FogRenderer.setupNoFog();
            mc.gameRenderer.overlayTexture().teardownOverlayColor();
            mc.gameRenderer.lightTexture().turnOffLightLayer();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private static float computeWorldOverlapFactor(
            TacticalSmokeCloudEntity cloud,
            Collection<TacticalSmokeCloudEntity> allClouds,
            float partialTick
    ) {
        double ex = Mth.lerp(partialTick, cloud.xOld, cloud.getX());
        double ey = cloud.getSmoothRenderY(partialTick);
        double ez = Mth.lerp(partialTick, cloud.zOld, cloud.getZ());
        float r = cloud.getCurrentRadius(partialTick);
        float overlapWeight = 0.0F;
        for (TacticalSmokeCloudEntity other : allClouds) {
            if (other == cloud || other.isRemoved()) {
                continue;
            }
            float otherOp = other.getCurrentOpacity(partialTick);
            if (otherOp <= 0.02F) {
                continue;
            }
            double ox = Mth.lerp(partialTick, other.xOld, other.getX());
            double oy = other.getSmoothRenderY(partialTick);
            double oz = Mth.lerp(partialTick, other.zOld, other.getZ());
            float otherR = other.getCurrentRadius(partialTick);
            double sumR = (r + otherR) * 1.15D;
            double dx = ex - ox;
            double dy = ey - oy;
            double dz = ez - oz;
            double dSq = dx * dx + dy * dy + dz * dz;
            if (dSq < sumR * sumR) {
                float prox = Mth.clamp(1.0F - (float) (Math.sqrt(dSq) / sumR), 0.0F, 1.0F);
                float smoothProx = prox * prox * (3.0F - 2.0F * prox);
                overlapWeight += smoothProx * otherOp;
            }
        }
        return Mth.clamp(1.0F / (1.0F + 0.36F * overlapWeight), 0.48F, 1.0F);
    }

    private static void ensureTextureFilter(Minecraft mc) {
        if (!smokeFilterApplied) {
            mc.getTextureManager().getTexture(TEX_SMOKE_PUFF).setFilter(true, false);
            smokeFilterApplied = true;
        }
    }

    private static void emitPuffs(
            VertexConsumer vc,
            Matrix4f viewMat,
            Matrix3f normalMat,
            Vector3f camRight,
            Vector3f camUp
    ) {
        for (int i = 0, n = ACTIVE_PUFFS.size(); i < n; i++) {
            PuffDraw p = ACTIVE_PUFFS.get(i);
            float cos = Mth.cos(p.rotRad);
            float sin = Mth.sin(p.rotRad);

            float rx = (camRight.x * cos - camUp.x * sin) * p.halfSize;
            float ry = (camRight.y * cos - camUp.y * sin) * p.halfSize;
            float rz = (camRight.z * cos - camUp.z * sin) * p.halfSize;

            float ux = (camRight.x * sin + camUp.x * cos) * p.halfSize;
            float uy = (camRight.y * sin + camUp.y * cos) * p.halfSize;
            float uz = (camRight.z * sin + camUp.z * cos) * p.halfSize;

            vc.vertex(viewMat, p.cx - rx - ux, p.cy - ry - uy, p.cz - rz - uz)
                    .color(p.r, p.g, p.b, p.a).uv(0.0F, 1.0F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(p.light)
                    .normal(normalMat, p.nx, p.ny, p.nz).endVertex();
            vc.vertex(viewMat, p.cx - rx + ux, p.cy - ry + uy, p.cz - rz + uz)
                    .color(p.r, p.g, p.b, p.a).uv(0.0F, 0.0F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(p.light)
                    .normal(normalMat, p.nx, p.ny, p.nz).endVertex();
            vc.vertex(viewMat, p.cx + rx + ux, p.cy + ry + uy, p.cz + rz + uz)
                    .color(p.r, p.g, p.b, p.a).uv(1.0F, 0.0F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(p.light)
                    .normal(normalMat, p.nx, p.ny, p.nz).endVertex();
            vc.vertex(viewMat, p.cx + rx - ux, p.cy + ry - uy, p.cz + rz - uz)
                    .color(p.r, p.g, p.b, p.a).uv(1.0F, 1.0F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(p.light)
                    .normal(normalMat, p.nx, p.ny, p.nz).endVertex();
        }
    }

    private static int appendCloudPuffs(
            Level level,
            TacticalSmokeCloudEntity entity,
            Vec3 camPos,
            float partialTick,
            float opacity,
            double distSqToCam,
            float overlapFactor,
            BlockPos.MutableBlockPos scanPos,
            int poolCursor
    ) {
        float radius = entity.getCurrentRadius(partialTick);
        float expand = entity.getExpandProgress(partialTick);
        float ageSec = entity.getSyncedAge(partialTick) / 20.0F;

        int rgb = entity.getColorRgb();
        float baseR = ((rgb >> 16) & 0xFF) / 255.0F;
        float baseG = ((rgb >> 8) & 0xFF) / 255.0F;
        float baseB = (rgb & 0xFF) / 255.0F;
        float luma = baseR * 0.299F + baseG * 0.587F + baseB * 0.114F;

        boolean isTearGas = entity.isTearGas();
        boolean isWp = entity.isWp();
        boolean isIr = entity.blocksThermal() && !isWp;
        boolean isBlackOil = !isIr && !isTearGas && !isWp && luma < 0.20F;
        float sat = Math.max(baseR, Math.max(baseG, baseB)) - Math.min(baseR, Math.min(baseG, baseB));
        boolean isColoredSignal = !isIr && !isTearGas && !isWp && !isBlackOil && sat > 0.22F;

        float radiusScale = Mth.clamp(entity.getRadius() / 13.0F, 0.82F, 1.18F);
        float heightScale;
        float baseAlpha;
        float puffScaleMult;
        int basePuffCount;

        GrenadeSpec.GasProfile gp = entity.getGasProfile();
        if (gp.isLowProfileMist()) {
            heightScale = 0.24F;
            baseAlpha = 0.16F;
            puffScaleMult = 0.52F * radiusScale;
            basePuffCount = 26;
        } else if (isTearGas) {
            heightScale = 0.48F;
            baseAlpha = 0.52F;
            puffScaleMult = 0.78F * radiusScale;
            basePuffCount = 74;
        } else if (isIr) {
            heightScale = 0.96F;
            baseAlpha = 1.00F;
            puffScaleMult = 1.08F * radiusScale;
            basePuffCount = 100;
        } else if (isWp) {
            heightScale = 1.68F;
            baseAlpha = 1.00F;
            puffScaleMult = 1.02F * radiusScale;
            basePuffCount = 104;
        } else if (isBlackOil) {
            heightScale = 0.92F;
            baseAlpha = 1.00F;
            puffScaleMult = 1.05F * radiusScale;
            basePuffCount = 102;
        } else if (isColoredSignal) {
            heightScale = 1.40F;
            baseAlpha = 0.99F;
            puffScaleMult = 1.02F * radiusScale;
            basePuffCount = 102;
        } else {
            heightScale = 0.90F;
            baseAlpha = 1.00F;
            puffScaleMult = 1.05F * radiusScale;
            basePuffCount = 104;
        }

        // 世界空间真实重叠减片 + 连续 smoothstep 距离 LOD，避免视角晃动与距离门槛处单帧突变闪现
        float camDist = (float) Math.sqrt(distSqToCam);
        float distT = Mth.clamp((camDist - 38.0F) / 67.0F, 0.0F, 1.0F);
        float distSmooth = distT * distT * (3.0F - 2.0F * distT);
        float distLodFactor = Mth.lerp(distSmooth, 1.0F, 0.40F);
        float keepRatio = Mth.clamp(overlapFactor * distLodFactor, 0.34F, 1.0F);
        puffScaleMult *= (1.0F + (1.0F - keepRatio) * 0.22F);

        double ex = Mth.lerp(partialTick, entity.xOld, entity.getX());
        double ey = entity.getSmoothRenderY(partialTick);
        double ez = Mth.lerp(partialTick, entity.zOld, entity.getZ());

        float breachStrength = entity.getBreachStrength(partialTick);
        float breachR = entity.getBreachRadius();
        double bx = entity.getBreachX();
        double by = entity.getBreachY();
        double bz = entity.getBreachZ();
        boolean hasBreach = breachStrength > 0.01F && breachR > 0.2F;

        scanPos.set(Mth.floor(ex), Mth.floor(ey + 1.5D), Mth.floor(ez));
        int cloudLight = LevelRenderer.getLightColor(level, scanPos);

        // 7×7 缓存高度场 + 双线性插值（每 10t 或显著位移刷新）
        HeightGridCache grid = HEIGHT_CACHE.computeIfAbsent(entity.getId(), k -> new HeightGridCache());
        grid.ensureFresh(level, ex, ey, ez, Math.max(2.0F, radius), scanPos);

        long seedBase = entity.getId() * 341873128712L + 132897987541L;
        int addedForCloud = 0;

        float fadeBand = 0.10F;
        for (int i = 0; i < basePuffCount && addedForCloud < MAX_PUFFS_PER_CLOUD; i++) {
            float rank = (i + 0.5F) / (float) basePuffCount;
            float lodAlpha = Mth.clamp((keepRatio * (1.0F + fadeBand) - rank) / fadeBand, 0.0F, 1.0F);
            if (lodAlpha <= 0.015F) {
                break;
            }
            long s = mix64(seedBase + i * 0x9E3779B97F4A7C15L);
            float u1 = frac(s);
            float u2 = frac(s >>> 16);
            float u3 = frac(s >>> 32);
            float u4 = frac(s >>> 48);
            long s2 = mix64(s ^ 0xBF58476D1CE4E5B9L);
            float u5 = frac(s2);
            float u6 = frac(s2 >>> 16);

            // 每片云的层位由自身固定索引哈希决定，彻底与减片数解耦，保证任何减片都不会引起瞬移洗牌
            int slotMod = (i * 37 + 13) % 100;
            int tier = (slotMod < 30) ? 0 : ((slotMod < 62) ? 1 : ((slotMod < 86) ? 2 : 3));
            float angle = u1 * Mth.TWO_PI + ageSec * (0.030F + 0.044F * u5) * ((i & 1) == 0 ? 1.0F : -1.0F);
            float radialNorm;
            float heightNorm;
            float shade;
            float sizeBlocks;
            float tierAlpha;
            float nx, ny, nz;

            if (tier == 0) {
                radialNorm = (float) Math.sqrt(u2) * 0.46F;
                heightNorm = 0.12F + u3 * 0.48F;
                shade = isBlackOil ? (0.76F + u4 * 0.14F) : (0.78F + u4 * 0.12F);
                sizeBlocks = Mth.lerp(u4, 6.2F, 8.6F);
                tierAlpha = 1.00F;
                nx = 0.10F; ny = 0.95F; nz = 0.29F;
            } else if (tier == 1) {
                radialNorm = 0.28F + (float) Math.sqrt(u2) * 0.50F;
                heightNorm = 0.10F + u3 * 0.52F;
                shade = isBlackOil ? (0.84F + u4 * 0.14F) : (0.86F + u4 * 0.12F);
                sizeBlocks = Mth.lerp(u4, 5.8F, 8.0F);
                tierAlpha = 0.98F;
                nx = 0.12F; ny = 0.92F; nz = 0.37F;
            } else if (tier == 2) {
                radialNorm = 0.24F + (float) Math.sqrt(u2) * 0.70F;
                heightNorm = 0.02F + u3 * 0.24F;
                shade = isBlackOil ? (0.82F + u4 * 0.14F) : (0.85F + u4 * 0.12F);
                sizeBlocks = Mth.lerp(u4, 5.4F, 7.6F);
                tierAlpha = 0.96F;
                nx = 0.18F; ny = 0.87F; nz = 0.46F;
            } else {
                radialNorm = 0.08F + (float) Math.sqrt(u2) * 0.64F;
                heightNorm = 0.60F + u3 * 0.42F;
                shade = isBlackOil ? (1.06F + u4 * 0.16F) : (1.00F + u4 * 0.11F);
                sizeBlocks = Mth.lerp(u4, 5.4F, 7.2F);
                tierAlpha = 0.91F;
                nx = 0.08F; ny = 0.97F; nz = 0.22F;
            }

            float driftPhase = ageSec * (0.28F + 0.24F * u5) + u6 * Mth.TWO_PI;
            float driftX = Mth.cos(driftPhase) * 0.38F * expand;
            float driftZ = Mth.sin(driftPhase * 0.87F) * 0.38F * expand;
            float riseBoost;
            if (isWp) {
                // M34 白磷高温热升腾烟柱：底层裙摆贴住燃烧地面，中上层持续向上翻腾拔高
                float tierLift = (tier == 2) ? 0.15F : (0.18F + heightNorm * 1.15F);
                riseBoost = 0.16F * Math.min(ageSec, 20.0F) * tierLift;
            } else if (isColoredSignal) {
                riseBoost = 0.068F * Math.min(ageSec, 16.0F) * (0.35F + heightNorm);
            } else {
                riseBoost = 0.020F * Math.min(ageSec, 12.0F);
            }

            float halfSize = (sizeBlocks * puffScaleMult * 0.5F) * (0.38F + 0.62F * expand);
            double wx = ex + Mth.cos(angle) * radialNorm * radius * 0.85F + driftX;
            double wz = ez + Mth.sin(angle) * radialNorm * radius * 0.85F + driftZ;

            double groundY = grid.sampleBilinear(wx, wz);
            double wy;
            double floorClamp;
            if (isWp) {
                // 白磷：底座紧贴燃烧地面，中上层向高空拔升翻腾（贴地起步 + 热升腾烟柱）
                double wpHeightAbove = Math.max(0.0D, ey - groundY);
                double wpGroundBlend = 0.0D;
                if (wpHeightAbove < 2.8D) {
                    double t = 1.0D - (wpHeightAbove / 2.8D);
                    wpGroundBlend = t * t * (3.0D - 2.0D * t);
                }
                double wpBaseY = (tier == 2)
                        ? Mth.lerp(0.88D * wpGroundBlend, ey, groundY)
                        : Mth.lerp(0.45D * wpGroundBlend, ey, groundY);
                wy = wpBaseY + heightNorm * radius * heightScale * 0.72D + riseBoost;
                floorClamp = Mth.lerp(wpGroundBlend, ey - halfSize * 0.30D, groundY + halfSize * 0.24D);
                wy = Math.max(floorClamp, wy);
            } else {
                // 平滑接地曲线：仅在实体距地 <3 格时按平滑过渡启用地形披覆，高空下落期间稳稳环绕实体，杜绝 9 格闪现接地
                double heightAboveGround = Math.max(0.0D, ey - groundY);
                double groundBlend = 0.0D;
                if (heightAboveGround < 3.0D) {
                    double t = 1.0D - (heightAboveGround / 3.0D);
                    groundBlend = t * t * (3.0D - 2.0D * t);
                }
                double drapeWeight = ((tier == 2) ? 0.95D : ((tier == 3) ? 0.45D : 0.80D)) * groundBlend;
                double baseY = Mth.lerp(drapeWeight, ey, groundY);
                wy = baseY + heightNorm * radius * heightScale * 0.70D + riseBoost;
                floorClamp = Mth.lerp(groundBlend, ey - halfSize * 0.35D, groundY + halfSize * 0.28D);
                wy = Math.max(floorClamp, wy);
            }

            float breachAlphaMult = 1.0F;
            if (hasBreach) {
                double px = wx - bx;
                double py = wy - by;
                double pz = wz - bz;
                double dBreachSq = px * px + py * py + pz * pz;
                float outerR = breachR * 1.38F;
                if (dBreachSq < (double) outerR * (double) outerR) {
                    float dBreach = (float) Math.sqrt(dBreachSq);
                    float u = Mth.clamp(1.0F - (dBreach / outerR), 0.0F, 1.0F);
                    float hole = u * u * (3.0F - 2.0F * u) * breachStrength;
                    double pushDist = hole * breachR * 0.52D;
                    double nxOut, nyOut, nzOut;
                    if (dBreach > 0.05F) {
                        nxOut = px / dBreach;
                        nyOut = py / dBreach;
                        nzOut = pz / dBreach;
                    } else {
                        double cosA = Mth.cos(angle);
                        double sinA = Mth.sin(angle);
                        double invLen = 1.0D / Math.sqrt(cosA * cosA + 0.35D * 0.35D + sinA * sinA);
                        nxOut = cosA * invLen;
                        nyOut = 0.35D * invLen;
                        nzOut = sinA * invLen;
                    }
                    wx += nxOut * pushDist;
                    wy = Math.max(floorClamp, wy + (nyOut + 0.22D) * pushDist);
                    wz += nzOut * pushDist;

                    float coreU = Mth.clamp(1.0F - (dBreach / (breachR * 1.05F)), 0.0F, 1.0F);
                    float coreHole = coreU * coreU * (3.0F - 2.0F * coreU) * breachStrength;
                    breachAlphaMult = Mth.clamp(1.0F - coreHole * 0.98F, 0.0F, 1.0F);
                    halfSize *= (1.0F - 0.24F * coreHole);
                }
            }

            float pr = baseR * shade;
            float pg = baseG * shade;
            float pb = baseB * shade;

            if (isColoredSignal && (tier == 3 || radialNorm > 0.68F)) {
                pr = Mth.lerp(0.22F, pr, 0.92F);
                pg = Mth.lerp(0.22F, pg, 0.92F);
                pb = Mth.lerp(0.22F, pb, 0.92F);
            } else if (isIr && (tier == 0 || tier == 2)) {
                pr *= 0.91F;
                pg *= 0.92F;
                pb *= 0.95F;
            }

            double dxCam = wx - camPos.x;
            double dyCam = wy - camPos.y;
            double dzCam = wz - camPos.z;
            double distSq = dxCam * dxCam + dyCam * dyCam + dzCam * dzCam;
            float dist = (float) Math.sqrt(distSq);
            float nearFade = Mth.clamp((dist - halfSize * 0.16F) / (halfSize * 0.48F), 0.28F, 1.0F);
            float alpha = Mth.clamp(baseAlpha * tierAlpha * opacity * nearFade * lodAlpha * breachAlphaMult, 0.0F, 1.0F);
            if (alpha <= 0.012F) {
                continue;
            }

            float rotRad = u6 * Mth.TWO_PI + ageSec * (0.10F + 0.13F * u5) * ((i & 1) == 0 ? 1.0F : -1.0F);
            PuffDraw slot = borrowPuff(poolCursor++);
            slot.set((float) dxCam, (float) dyCam, (float) dzCam, halfSize, rotRad,
                    Mth.clamp(pr, 0.02F, 1.0F),
                    Mth.clamp(pg, 0.02F, 1.0F),
                    Mth.clamp(pb, 0.02F, 1.0F),
                    alpha, distSq, cloudLight, nx, ny, nz);
            ACTIVE_PUFFS.add(slot);
            addedForCloud++;
        }

        // 仅纯抗红外多光谱烟幕（!isWp）混入漂移黄铜/银白金属气溶胶亮斑（随距离连续淡出）
        float glintT = Mth.clamp((camDist - 38.0F) / 20.0F, 0.0F, 1.0F);
        float glintFade = 1.0F - (glintT * glintT * (3.0F - 2.0F * glintT));
        if (isIr && glintFade > 0.02F) {
            int glintCount = 12;
            for (int g = 0; g < glintCount && addedForCloud < MAX_PUFFS_PER_CLOUD; g++) {
                long s = mix64(seedBase ^ (g * 0x517CC1B727220A95L + 0x123456789ABCDEFL));
                float u1 = frac(s);
                float u2 = frac(s >>> 16);
                float u3 = frac(s >>> 32);
                float u4 = frac(s >>> 48);

                float angle = u1 * Mth.TWO_PI + ageSec * (0.18F + 0.14F * u4);
                float rad = (0.18F + (float) Math.sqrt(u2) * 0.72F) * radius * 0.84F;
                double wx = ex + Mth.cos(angle) * rad;
                double wz = ez + Mth.sin(angle) * rad;
                double groundY = grid.sampleBilinear(wx, wz);
                double heightAboveGround = Math.max(0.0D, ey - groundY);
                double blend = heightAboveGround < 3.0D ? (1.0D - heightAboveGround / 3.0D) : 0.0D;
                double baseY = Mth.lerp(blend * blend * (3.0D - 2.0D * blend), ey, groundY);
                double wy = baseY + 0.55D + u3 * radius * 0.65D;

                float glintBreachAlpha = 1.0F;
                if (hasBreach) {
                    double px = wx - bx;
                    double py = wy - by;
                    double pz = wz - bz;
                    double dBreachSq = px * px + py * py + pz * pz;
                    float outerR = breachR * 1.38F;
                    if (dBreachSq < (double) outerR * (double) outerR) {
                        float dBreach = (float) Math.sqrt(dBreachSq);
                        float u = Mth.clamp(1.0F - (dBreach / outerR), 0.0F, 1.0F);
                        float hole = u * u * (3.0F - 2.0F * u) * breachStrength;
                        double pushDist = hole * breachR * 0.52D;
                        if (dBreach > 0.05F) {
                            wx += (px / dBreach) * pushDist;
                            wy += ((py / dBreach) + 0.22D) * pushDist;
                            wz += (pz / dBreach) * pushDist;
                        }
                        float coreU = Mth.clamp(1.0F - (dBreach / (breachR * 1.05F)), 0.0F, 1.0F);
                        float coreHole = coreU * coreU * (3.0F - 2.0F * coreU) * breachStrength;
                        glintBreachAlpha = Mth.clamp(1.0F - coreHole * 0.98F, 0.0F, 1.0F);
                    }
                }

                float twinkle = 0.35F + 0.65F * Math.abs(Mth.sin(ageSec * (3.2F + u4 * 4.0F) + g * 1.9F));
                float alpha = Mth.clamp(0.62F * twinkle * opacity * glintFade * glintBreachAlpha, 0.0F, 0.78F);
                if (alpha <= 0.03F) {
                    continue;
                }
                boolean brass = (g & 1) == 0;
                double dxCam = wx - camPos.x;
                double dyCam = wy - camPos.y;
                double dzCam = wz - camPos.z;
                double distSq = dxCam * dxCam + dyCam * dyCam + dzCam * dzCam;

                PuffDraw slot = borrowPuff(poolCursor++);
                slot.set((float) dxCam, (float) dyCam, (float) dzCam, 0.28F + 0.18F * u4, angle,
                        brass ? 0.96F : 0.90F,
                        brass ? 0.86F : 0.93F,
                        brass ? 0.56F : 0.98F,
                        alpha, distSq, 0xF000F0, 0.0F, 1.0F, 0.0F);
                ACTIVE_PUFFS.add(slot);
                addedForCloud++;
            }
        }

        return poolCursor;
    }

    private static double scanGroundY(Level level, double wx, double refY, double wz, BlockPos.MutableBlockPos cursor) {
        int bx = Mth.floor(wx);
        int bz = Mth.floor(wz);
        int baseY = Mth.floor(refY);
        int topY = Math.min(level.getMaxBuildHeight() - 1, baseY + 3);
        int botY = Math.max(level.getMinBuildHeight(), baseY - 9);

        boolean prevOpen = isOpenAirState(level.getBlockState(cursor.set(bx, topY + 1, bz)));
        for (int y = topY; y >= botY; y--) {
            cursor.set(bx, y, bz);
            BlockState state = level.getBlockState(cursor);
            boolean open = isOpenAirState(state);
            if (!open) {
                if (prevOpen) {
                    return y + 1.0D;
                }
            } else {
                prevOpen = true;
            }
        }
        // 未在 [refY+3 .. refY-9] 找到地面时返回低于 refY 12 格的哨兵高度，避免高空烟幕误判贴地并在 9 格边界处突变
        return refY - 12.0D;
    }

    private static boolean isOpenAirState(BlockState state) {
        if (!state.getFluidState().isEmpty()) {
            return false;
        }
        return state.isAir() || (state.canBeReplaced() && !state.blocksMotion());
    }

    private static PuffDraw borrowPuff(int index) {
        while (PUFF_POOL.size() <= index) {
            PUFF_POOL.add(new PuffDraw());
        }
        return PUFF_POOL.get(index);
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static float frac(long bits) {
        return ((bits & 0xFFFFL) / 65536.0F);
    }

    /**
     * 每团烟幕独立维护的 7×7 地形高度场缓存（每 10t 或显著移动时刷新一次，双线性插值彻底消除跨台阶跳动）。
     */
    private static final class HeightGridCache {
        private static final int N = 7;
        private final double[] heights = new double[N * N];
        private long lastRefreshTime = Long.MIN_VALUE;
        private double cachedEx, cachedEy, cachedEz;
        private double halfSpan;
        private double originX, originZ, step;

        void ensureFresh(Level level, double ex, double ey, double ez, float radius, BlockPos.MutableBlockPos scanPos) {
            long gameTime = level.getGameTime();
            double targetHalfSpan = Math.max(2.0D, radius * 1.05D);
            boolean needsRefresh = this.lastRefreshTime == Long.MIN_VALUE
                    || (gameTime - this.lastRefreshTime) >= 10L
                    || Math.abs(ex - this.cachedEx) > 0.75D
                    || Math.abs(ez - this.cachedEz) > 0.75D
                    || Math.abs(ey - this.cachedEy) > 0.75D
                    || Math.abs(targetHalfSpan - this.halfSpan) > 0.75D;
            if (!needsRefresh) {
                return;
            }
            this.lastRefreshTime = gameTime;
            this.cachedEx = ex;
            this.cachedEy = ey;
            this.cachedEz = ez;
            this.halfSpan = targetHalfSpan;
            this.originX = ex - targetHalfSpan;
            this.originZ = ez - targetHalfSpan;
            this.step = (targetHalfSpan * 2.0D) / (N - 1);

            for (int gz = 0; gz < N; gz++) {
                double wz = this.originZ + gz * this.step;
                for (int gx = 0; gx < N; gx++) {
                    double wx = this.originX + gx * this.step;
                    this.heights[gz * N + gx] = scanGroundY(level, wx, ey, wz, scanPos);
                }
            }
        }

        double sampleBilinear(double wx, double wz) {
            if (this.step <= 1.0E-4D) {
                return this.cachedEy;
            }
            double fx = Mth.clamp((wx - this.originX) / this.step, 0.0D, N - 1.0001D);
            double fz = Mth.clamp((wz - this.originZ) / this.step, 0.0D, N - 1.0001D);
            int x0 = (int) Math.floor(fx);
            int z0 = (int) Math.floor(fz);
            int x1 = Math.min(N - 1, x0 + 1);
            int z1 = Math.min(N - 1, z0 + 1);
            double tx = fx - x0;
            double tz = fz - z0;

            double h00 = this.heights[z0 * N + x0];
            double h10 = this.heights[z0 * N + x1];
            double h01 = this.heights[z1 * N + x0];
            double h11 = this.heights[z1 * N + x1];

            double hx0 = h00 + (h10 - h00) * tx;
            double hx1 = h01 + (h11 - h01) * tx;
            return hx0 + (hx1 - hx0) * tz;
        }
    }

    private static final class PuffDraw {
        float cx, cy, cz;
        float halfSize;
        float rotRad;
        float r, g, b, a;
        double distSq;
        int light;
        float nx, ny, nz;

        void set(float cx, float cy, float cz, float halfSize, float rotRad,
                 float r, float g, float b, float a, double distSq, int light,
                 float nx, float ny, float nz) {
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
            this.halfSize = halfSize;
            this.rotRad = rotRad;
            this.r = r;
            this.g = g;
            this.b = b;
            this.a = a;
            this.distSq = distSq;
            this.light = light;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
        }
    }

    private static final class SmokeRenderTypes extends RenderStateShard {
        private SmokeRenderTypes() {
            super("tacz_bnb_smoke_types", () -> {}, () -> {});
        }

        private static RenderType createSmokeType(ResourceLocation texture) {
            RenderType.CompositeState state = RenderType.CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                    .setTextureState(new TextureStateShard(texture, true, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setLightmapState(LIGHTMAP)
                    .setOverlayState(OVERLAY)
                    .createCompositeState(false);
            return RenderType.create(
                    "tacz_bnb_smoke_billboard",
                    DefaultVertexFormat.NEW_ENTITY,
                    VertexFormat.Mode.QUADS,
                    4096,
                    false,
                    false,
                    state
            );
        }
    }
}
