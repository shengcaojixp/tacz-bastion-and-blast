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
import com.taczbastion.client.TaskLightSpotlightRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 3D 爆炸空气激波渲染器（凝结激波球壳 + 温压二次热浪内壳 + 贴地马赫杆冲刷环）：
 * - 与 SmokeCloudRenderer 保持完全一致的双管线兼容设计：
 *   - Oculus/Iris 光影模式下跳过 Shadow Pass，在 Stage.AFTER_PARTICLES 接入 gbuffers_entities_translucent；
 *   - 原版模式下在 Stage.AFTER_LEVEL 恢复真实视图矩阵并使用 NEW_ENTITY + EntityTranslucent 着色器；
 * - 全静态预计算单位球面与圆环网格表，渲染阶段零堆内存分配与零三角函数开销；
 * - 使用 System.nanoTime() 推进高帧率无顿挫激波膨胀动画。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ShockwaveRenderer {
    private static final ResourceLocation TEX_SHOCKWAVE =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "textures/effect/shockwave_wave.png");

    private static final RenderType SHOCKWAVE_TYPE = ShockwaveRenderTypes.createType(TEX_SHOCKWAVE);

    private static final int MAX_ACTIVE_WAVES = 24;
    private static final int LAT_SEGMENTS = 10;
    private static final int LON_SEGMENTS = 20;
    private static final int RING_SEGMENTS = 28;

    private static final float[] SPHERE_NX = new float[(LAT_SEGMENTS + 1) * (LON_SEGMENTS + 1)];
    private static final float[] SPHERE_NY = new float[(LAT_SEGMENTS + 1) * (LON_SEGMENTS + 1)];
    private static final float[] SPHERE_NZ = new float[(LAT_SEGMENTS + 1) * (LON_SEGMENTS + 1)];
    private static final float[] RING_COS = new float[RING_SEGMENTS + 1];
    private static final float[] RING_SIN = new float[RING_SEGMENTS + 1];

    static {
        int cols = LON_SEGMENTS + 1;
        for (int lat = 0; lat <= LAT_SEGMENTS; lat++) {
            double phi = (lat / (double) LAT_SEGMENTS) * Math.PI;
            float sinPhi = (float) Math.sin(phi);
            float cosPhi = (float) Math.cos(phi);
            for (int lon = 0; lon <= LON_SEGMENTS; lon++) {
                double theta = (lon / (double) LON_SEGMENTS) * (Math.PI * 2.0D);
                int idx = lat * cols + lon;
                SPHERE_NX[idx] = sinPhi * (float) Math.cos(theta);
                SPHERE_NY[idx] = cosPhi;
                SPHERE_NZ[idx] = sinPhi * (float) Math.sin(theta);
            }
        }
        for (int i = 0; i <= RING_SEGMENTS; i++) {
            double a = (i / (double) RING_SEGMENTS) * (Math.PI * 2.0D);
            RING_COS[i] = (float) Math.cos(a);
            RING_SIN[i] = (float) Math.sin(a);
        }
    }

    private static final List<ShockwaveInstance> ACTIVE_WAVES = new ArrayList<>();
    private static boolean filterApplied = false;

    private ShockwaveRenderer() {
    }

    public static void spawnShockwave(
            double x,
            double y,
            double z,
            float maxRadius,
            double groundY,
            boolean thermobaric,
            boolean wp
    ) {
        if (ACTIVE_WAVES.size() >= MAX_ACTIVE_WAVES) {
            ACTIVE_WAVES.remove(0);
        }
        float safeRadius = Mth.clamp(maxRadius, 2.5F, 24.0F);
        float durationSec = thermobaric ? 0.30F : (wp ? 0.20F : 0.22F);
        ACTIVE_WAVES.add(new ShockwaveInstance(x, y, z, safeRadius, groundY, durationSec, thermobaric, wp, System.nanoTime()));
    }

    public static void clearAll() {
        ACTIVE_WAVES.clear();
        filterApplied = false;
    }

    public static void resetFilterFlags() {
        filterApplied = false;
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (ACTIVE_WAVES.isEmpty()) {
            return;
        }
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

        long nowNs = System.nanoTime();
        Iterator<ShockwaveInstance> pruneIt = ACTIVE_WAVES.iterator();
        while (pruneIt.hasNext()) {
            ShockwaveInstance w = pruneIt.next();
            float ageSec = (nowNs - w.startNs) / 1.0E9F;
            if (ageSec < 0.0F || ageSec >= w.durationSec) {
                pruneIt.remove();
            }
        }
        if (ACTIVE_WAVES.isEmpty()) {
            return;
        }

        if (BlastClientEffects.isScreenFullyOccludedBySmokeVeil()) {
            return;
        }

        if (!filterApplied) {
            mc.getTextureManager().getTexture(TEX_SHOCKWAVE).setFilter(true, false);
            filterApplied = true;
        }

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        float partialTick = event.getPartialTick();

        if (oculus) {
            PoseStack poseStack = event.getPoseStack();
            Matrix4f viewMat = poseStack.last().pose();
            Matrix3f normalMat = poseStack.last().normal();
            MultiBufferSource.BufferSource src = mc.renderBuffers().bufferSource();
            VertexConsumer vc = src.getBuffer(SHOCKWAVE_TYPE);
            emitAllWaves(level, camPos, nowNs, vc, viewMat, normalMat);
            src.endBatch(SHOCKWAVE_TYPE);
            return;
        }

        Matrix3f normalMat = new Matrix3f(RenderSystem.getInverseViewRotationMatrix()).invert();
        Matrix4f viewMat = new Matrix4f().set(normalMat);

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
        RenderSystem.setShaderTexture(0, TEX_SHOCKWAVE);

        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        try {
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
            emitAllWaves(level, camPos, nowNs, buf, viewMat, normalMat);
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

    private static void emitAllWaves(
            ClientLevel level,
            Vec3 camPos,
            long nowNs,
            VertexConsumer vc,
            Matrix4f viewMat,
            Matrix3f normalMat
    ) {
        BlockPos.MutableBlockPos posCursor = new BlockPos.MutableBlockPos();
        for (int i = 0, n = ACTIVE_WAVES.size(); i < n; i++) {
            ShockwaveInstance wave = ACTIVE_WAVES.get(i);
            double dSq = (wave.x - camPos.x) * (wave.x - camPos.x)
                    + (wave.y - camPos.y) * (wave.y - camPos.y)
                    + (wave.z - camPos.z) * (wave.z - camPos.z);
            if (dSq > 165.0D * 165.0D) {
                continue;
            }
            float t = Mth.clamp(((nowNs - wave.startNs) / 1.0E9F) / wave.durationSec, 0.0F, 1.0F);
            float radius = Mth.lerp((float) Math.pow(t, 0.56D), 0.35F, wave.maxRadius);
            float fadeIn = Mth.clamp(t / 0.08F, 0.0F, 1.0F);
            float baseAlpha = fadeIn * (float) Math.pow(1.0F - t, 1.45D) * (wave.thermobaric ? 0.42F : 0.34F);
            if (baseAlpha <= 0.008F) {
                continue;
            }

            posCursor.set(Mth.floor(wave.x), Mth.floor(wave.y + 0.3D), Mth.floor(wave.z));
            int rawLight = LevelRenderer.getLightColor(level, posCursor);
            int light = LightTexture.pack(Math.max(5, LightTexture.block(rawLight)), Math.max(4, LightTexture.sky(rawLight)));

            float cx = (float) (wave.x - camPos.x);
            float cy = (float) (wave.y - camPos.y);
            float cz = (float) (wave.z - camPos.z);

            float cr = wave.thermobaric ? 0.98F : 0.90F;
            float cg = wave.thermobaric ? 0.92F : 0.92F;
            float cb = wave.thermobaric ? 0.84F : 0.95F;

            // 1) 三维凝结激波球壳（边缘菲涅尔增强，居中柔和消退）
            emitFresnelDome(vc, viewMat, normalMat, cx, cy, cz, radius, cr, cg, cb, baseAlpha, light);

            // 2) 温压弹二次燃料空气内波壳
            if (wave.thermobaric && t < 0.65F) {
                float heatT = 1.0F - (t / 0.65F);
                float heatAlpha = fadeIn * heatT * heatT * 0.28F;
                if (heatAlpha > 0.008F) {
                    emitFresnelDome(vc, viewMat, normalMat, cx, cy, cz, radius * 0.74F,
                            1.00F, 0.66F, 0.30F, heatAlpha, 0xF000F0);
                }
            }

            // 3) 贴地马赫杆冲刷波环（空爆离地 <=7.5m 时在地表高速掠过）
            if (Double.isFinite(wave.groundY) && wave.groundY <= wave.y + 1.5D && (wave.y - wave.groundY) <= 7.5D) {
                float groundProx = Mth.clamp(1.0F - (float) Math.max(0.0D, wave.y - wave.groundY) / 8.5F, 0.0F, 1.0F);
                float ringAlpha = baseAlpha * groundProx * 0.85F;
                if (ringAlpha > 0.008F) {
                    float ringY = (float) (wave.groundY + 0.14D - camPos.y);
                    emitGroundMachRing(vc, viewMat, normalMat, cx, ringY, cz,
                            radius * 0.58F, radius * 1.06F, cr, cg, cb, ringAlpha, light);
                }
            }
        }
    }

    private static void emitFresnelDome(
            VertexConsumer vc,
            Matrix4f viewMat,
            Matrix3f normalMat,
            float cx,
            float cy,
            float cz,
            float radius,
            float r,
            float g,
            float b,
            float baseAlpha,
            int light
    ) {
        int cols = LON_SEGMENTS + 1;
        for (int lat = 0; lat < LAT_SEGMENTS; lat++) {
            int rowA = lat * cols;
            int rowB = (lat + 1) * cols;
            for (int lon = 0; lon < LON_SEGMENTS; lon++) {
                float u0 = lon / (float) LON_SEGMENTS;
                float u1 = (lon + 1) / (float) LON_SEGMENTS;
                int i00 = rowA + lon;
                int i10 = rowB + lon;
                int i11 = rowB + lon + 1;
                int i01 = rowA + lon + 1;

                emitDomeVertex(vc, viewMat, normalMat, cx, cy, cz, radius, i00, u0, 0.71F, r, g, b, baseAlpha, light);
                emitDomeVertex(vc, viewMat, normalMat, cx, cy, cz, radius, i10, u0, 0.77F, r, g, b, baseAlpha, light);
                emitDomeVertex(vc, viewMat, normalMat, cx, cy, cz, radius, i11, u1, 0.77F, r, g, b, baseAlpha, light);
                emitDomeVertex(vc, viewMat, normalMat, cx, cy, cz, radius, i01, u1, 0.71F, r, g, b, baseAlpha, light);
            }
        }
    }

    private static void emitDomeVertex(
            VertexConsumer vc,
            Matrix4f viewMat,
            Matrix3f normalMat,
            float cx,
            float cy,
            float cz,
            float radius,
            int tableIdx,
            float u,
            float v,
            float r,
            float g,
            float b,
            float baseAlpha,
            int light
    ) {
        float nx = SPHERE_NX[tableIdx];
        float ny = SPHERE_NY[tableIdx];
        float nz = SPHERE_NZ[tableIdx];
        float vx = cx + nx * radius;
        float vy = cy + ny * radius;
        float vz = cz + nz * radius;

        float distSq = vx * vx + vy * vy + vz * vz;
        float fresnel = 1.0F;
        if (distSq > 1.0E-4F) {
            float invDist = 1.0F / Mth.sqrt(distSq);
            float ndotv = Math.abs(nx * vx * invDist + ny * vy * invDist + nz * vz * invDist);
            float limb = Mth.clamp(1.0F - ndotv, 0.0F, 1.0F);
            fresnel = 0.10F + 0.90F * (float) Math.pow(limb, 1.75D);
        }
        float alpha = Mth.clamp(baseAlpha * fresnel, 0.0F, 0.92F);

        vc.vertex(viewMat, vx, vy, vz)
                .color(r, g, b, alpha)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(normalMat, nx, ny, nz)
                .endVertex();
    }

    private static void emitGroundMachRing(
            VertexConsumer vc,
            Matrix4f viewMat,
            Matrix3f normalMat,
            float cx,
            float y,
            float cz,
            float innerR,
            float outerR,
            float r,
            float g,
            float b,
            float alpha,
            int light
    ) {
        for (int i = 0; i < RING_SEGMENTS; i++) {
            float c0 = RING_COS[i];
            float s0 = RING_SIN[i];
            float c1 = RING_COS[i + 1];
            float s1 = RING_SIN[i + 1];

            float u0 = i / (float) RING_SEGMENTS;
            float u1 = (i + 1) / (float) RING_SEGMENTS;

            vc.vertex(viewMat, cx + c0 * innerR, y, cz + s0 * innerR)
                    .color(r, g, b, alpha).uv(u0, 0.05F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                    .normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
            vc.vertex(viewMat, cx + c0 * outerR, y, cz + s0 * outerR)
                    .color(r, g, b, alpha).uv(u0, 0.98F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                    .normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
            vc.vertex(viewMat, cx + c1 * outerR, y, cz + s1 * outerR)
                    .color(r, g, b, alpha).uv(u1, 0.98F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                    .normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
            vc.vertex(viewMat, cx + c1 * innerR, y, cz + s1 * innerR)
                    .color(r, g, b, alpha).uv(u1, 0.05F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                    .normal(normalMat, 0.0F, 1.0F, 0.0F).endVertex();
        }
    }

    private static final class ShockwaveInstance {
        final double x, y, z;
        final float maxRadius;
        final double groundY;
        final float durationSec;
        final boolean thermobaric;
        final boolean wp;
        final long startNs;

        private ShockwaveInstance(
                double x,
                double y,
                double z,
                float maxRadius,
                double groundY,
                float durationSec,
                boolean thermobaric,
                boolean wp,
                long startNs
        ) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.maxRadius = maxRadius;
            this.groundY = groundY;
            this.durationSec = durationSec;
            this.thermobaric = thermobaric;
            this.wp = wp;
            this.startNs = startNs;
        }
    }

    private static final class ShockwaveRenderTypes extends RenderStateShard {
        private ShockwaveRenderTypes() {
            super("tacz_bnb_shockwave_types", () -> {}, () -> {});
        }

        private static RenderType createType(ResourceLocation texture) {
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
                    "tacz_bnb_shockwave_dome",
                    DefaultVertexFormat.NEW_ENTITY,
                    VertexFormat.Mode.QUADS,
                    2048,
                    false,
                    false,
                    state
            );
        }
    }
}
