package com.taczbastion.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.taczbastion.BastionConfig;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.entity.BallisticDummyEntity;
import com.taczbastion.item.HelmetModuleItem;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 导轨战术阅读灯（Task Light）基于深度缓冲的多光源屏幕空间聚光灯渲染器：
 * - 同时收集本地玩家、附近玩家与假人身上已开启的盔灯（最多 8 盏），投射完全一致的圆形聚光光斑；
 * - 每个外部光源均带轻量射线防穿墙截断；启用 Oculus/Iris 光影包时自动退避交由服务端安全光源兜底。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class TaskLightSpotlightRenderer {
    private static final int MAX_LIGHTS = 8;
    private static final int IDLE_RELEASE_FRAMES = 200;

    private static final Vector3f WHITE_TINT = new Vector3f(1.0F, 0.972F, 0.910F);
    private static final Vector3f RED_TINT = new Vector3f(1.0F, 0.16F, 0.12F);

    private record SpotBeam(Vector3f originView, Vector3f dirView, float maxRange, float power, Vector3f color) {
    }

    private static final List<SpotBeam> CAPTURED_MODEL_BEAMS = new ArrayList<>(MAX_LIGHTS);
    private static final Set<Integer> CAPTURED_ENTITY_IDS = new HashSet<>();
    private static final Matrix4f CAPTURED_PROJ_MAT = new Matrix4f();
    private static boolean hasCapturedProjMat = false;
    private static boolean usedThisFrame = false;
    private static int idleFrames = 0;
    private static ShaderInstance spotlightShader;
    private static RenderTarget depthCopyTarget;

    private static boolean irisChecked = false;
    private static Object irisApiInstance;
    private static Method irisIsShaderPackInUse;
    private static Method irisIsRenderingShadowPass;
    private static BastionConfig.TaskLightVolumetricQuality detectedAutoQuality;

    private TaskLightSpotlightRenderer() {
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        releaseResources();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            releaseResources();
        }
    }

    public static void releaseResources() {
        CAPTURED_MODEL_BEAMS.clear();
        CAPTURED_ENTITY_IDS.clear();
        hasCapturedProjMat = false;
        usedThisFrame = false;
        idleFrames = 0;
        if (depthCopyTarget != null) {
            depthCopyTarget.destroyBuffers();
            depthCopyTarget = null;
        }
    }

    @SubscribeEvent
    public static void onRenderTickStart(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            CAPTURED_MODEL_BEAMS.clear();
            CAPTURED_ENTITY_IDS.clear();
            hasCapturedProjMat = false;
            usedThisFrame = false;
        } else if (event.phase == TickEvent.Phase.END) {
            if (usedThisFrame) {
                idleFrames = 0;
                usedThisFrame = false;
            } else if (depthCopyTarget != null && ++idleFrames > IDLE_RELEASE_FRAMES) {
                releaseResources();
            }
        }
    }

    /**
     * 直接从 HelmetModuleRenderer 渲染主灯杯(Cube 8)时的 PoseStack 抓取真实 3D 视图坐标与朝向，
     * 使地面聚光与 3D 体积光 100% 绑死在模型灯口上；视野外被剔除的实体在 collectActiveBeams 中自动兜底补光。
     */
    public static void registerRenderedModelBeam(int entityId, Matrix4f modelViewMat, boolean isRed, float maxRange) {
        if (entityId >= 0) {
            CAPTURED_ENTITY_IDS.add(entityId);
        }
        if (CAPTURED_MODEL_BEAMS.size() >= MAX_LIGHTS) {
            return;
        }
        Vector3f originView = modelViewMat.transformPosition(new Vector3f(0.0F, 0.0F, 0.0F));
        float sin7 = (float) Math.sin(Math.toRadians(7.0D));
        float cos7 = (float) Math.cos(Math.toRadians(7.0D));
        Vector3f dirView = modelViewMat.transformDirection(new Vector3f(0.0F, -sin7, -cos7)).normalize();
        CAPTURED_MODEL_BEAMS.add(createSpotBeam(originView, dirView, isRed, maxRange));
    }

    public static void setShader(ShaderInstance shader) {
        spotlightShader = shader;
    }

    private static void ensureIrisInitialized() {
        if (irisChecked) {
            return;
        }
        irisChecked = true;
        try {
            Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Method getInst = apiClass.getMethod("getInstance");
            irisApiInstance = getInst.invoke(null);
            irisIsShaderPackInUse = apiClass.getMethod("isShaderPackInUse");
            try {
                irisIsRenderingShadowPass = apiClass.getMethod("isRenderingShadowPass");
            } catch (Throwable ignored) {
                irisIsRenderingShadowPass = null;
            }
        } catch (Throwable ignored) {
            irisApiInstance = null;
            irisIsShaderPackInUse = null;
            irisIsRenderingShadowPass = null;
        }
    }

    public static boolean isOculusShaderActive() {
        ensureIrisInitialized();
        if (irisApiInstance != null && irisIsShaderPackInUse != null) {
            try {
                Object res = irisIsShaderPackInUse.invoke(irisApiInstance);
                return Boolean.TRUE.equals(res);
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    public static boolean isOculusRenderingShadowPass() {
        ensureIrisInitialized();
        if (irisApiInstance != null && irisIsRenderingShadowPass != null) {
            try {
                Object res = irisIsRenderingShadowPass.invoke(irisApiInstance);
                return Boolean.TRUE.equals(res);
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            CAPTURED_PROJ_MAT.set(RenderSystem.getProjectionMatrix());
            hasCapturedProjMat = true;
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER || spotlightShader == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player localPlayer = mc.player;
        if (localPlayer == null || mc.level == null || isOculusShaderActive()) {
            return;
        }

        List<SpotBeam> beams = collectActiveBeams(mc, localPlayer, event.getCamera(), event.getPartialTick());
        CAPTURED_MODEL_BEAMS.clear();
        CAPTURED_ENTITY_IDS.clear();
        if (beams.isEmpty()) {
            return;
        }

        RenderTarget mainTarget = mc.getMainRenderTarget();
        int width = mainTarget.width;
        int height = mainTarget.height;
        if (width <= 0 || height <= 0) {
            return;
        }
        usedThisFrame = true;
        if (depthCopyTarget == null
                || depthCopyTarget.width != width
                || depthCopyTarget.height != height
                || depthCopyTarget.isStencilEnabled() != mainTarget.isStencilEnabled()) {
            if (depthCopyTarget != null) {
                depthCopyTarget.destroyBuffers();
            }
            depthCopyTarget = new TextureTarget(width, height, true, Minecraft.ON_OSX);
            if (mainTarget.isStencilEnabled()) {
                depthCopyTarget.enableStencil();
                depthCopyTarget.resize(width, height, Minecraft.ON_OSX);
            }
        }

        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthCopyTarget.frameBufferId);
            GL30.glBlitFramebuffer(
                    0, 0, width, height,
                    0, 0, width, height,
                    GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT,
                    GL11.GL_NEAREST
            );
        } finally {
            mainTarget.bindWrite(false);
        }

        // 使用在 AFTER_SOLID_BLOCKS 阶段捕获的、实际写入 DepthSampler 的投影矩阵（含 View Bobbing）
        Matrix4f invProj = new Matrix4f(hasCapturedProjMat ? CAPTURED_PROJ_MAT : RenderSystem.getProjectionMatrix()).invert();
        spotlightShader.setSampler("DiffuseSampler", depthCopyTarget.getColorTextureId());
        spotlightShader.setSampler("DepthSampler", depthCopyTarget.getDepthTextureId());
        if (spotlightShader.getUniform("InvProjMat") != null) {
            spotlightShader.getUniform("InvProjMat").set(invProj);
        }
        int count = Math.min(MAX_LIGHTS, beams.size());
        if (spotlightShader.getUniform("LightCount") != null) {
            spotlightShader.getUniform("LightCount").set((float) count);
        }
        if (spotlightShader.getUniform("VolumetricSteps") != null) {
            spotlightShader.getUniform("VolumetricSteps").set((float) resolveVolumetricQuality().getSteps());
        }
        for (int i = 0; i < count; i++) {
            SpotBeam b = beams.get(i);
            if (spotlightShader.getUniform("LightOrigin" + i) != null) {
                spotlightShader.getUniform("LightOrigin" + i).set(b.originView().x, b.originView().y, b.originView().z, b.maxRange());
            }
            if (spotlightShader.getUniform("SpotDir" + i) != null) {
                spotlightShader.getUniform("SpotDir" + i).set(b.dirView().x, b.dirView().y, b.dirView().z, b.power());
            }
            if (spotlightShader.getUniform("SpotColor" + i) != null) {
                spotlightShader.getUniform("SpotColor" + i).set(b.color().x, b.color().y, b.color().z);
            }
        }

        try {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableBlend();
            RenderSystem.setShader(() -> spotlightShader);

            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder buf = tesselator.getBuilder();
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            buf.vertex(-1.0D, -1.0D, 0.0D).uv(0.0F, 0.0F).endVertex();
            buf.vertex(1.0D, -1.0D, 0.0D).uv(1.0F, 0.0F).endVertex();
            buf.vertex(1.0D, 1.0D, 0.0D).uv(1.0F, 1.0F).endVertex();
            buf.vertex(-1.0D, 1.0D, 0.0D).uv(0.0F, 1.0F).endVertex();
            BufferUploader.drawWithShader(buf.end());
        } finally {
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
        }
    }

    private static List<SpotBeam> collectActiveBeams(Minecraft mc, Player localPlayer, Camera cam, float pt) {
        List<SpotBeam> beams = new ArrayList<>(MAX_LIGHTS);

        // 1) 本地玩家第一人称看不到头盔模型，沿用精准第一人称视图空间光束
        ItemStack localHelmet = ArmorSlotHelper.getEquippedHelmet(localPlayer);
        if (isValidActiveTaskLight(localHelmet) && mc.options.getCameraType().isFirstPerson()) {
            boolean auxBoost = HelmetStorage.isAuxPowerActive(localHelmet);
            boolean leftOn = HelmetStorage.isRailTaskLightActive(localHelmet, false);
            boolean rightOn = HelmetStorage.isRailTaskLightActive(localHelmet, true);
            if (leftOn) {
                int mode = HelmetStorage.getRailTaskLightMode(localHelmet, false);
                boolean isRed = mode == HelmetStorage.TASK_LIGHT_MODE_RED;
                String key = getRailModelKey(localHelmet, false);
                beams.add(new SpotBeam(
                        new Vector3f(-0.20F, 0.14F, 0.02F),
                        new Vector3f(0.022F, -0.015F, -1.0F).normalize(),
                        resolveTaskLightRange(key, isRed, auxBoost),
                        resolveTaskLightPower(key, isRed, auxBoost),
                        isRed ? RED_TINT : WHITE_TINT
                ));
            }
            if (rightOn) {
                int mode = HelmetStorage.getRailTaskLightMode(localHelmet, true);
                boolean isRed = mode == HelmetStorage.TASK_LIGHT_MODE_RED;
                String key = getRailModelKey(localHelmet, true);
                beams.add(new SpotBeam(
                        new Vector3f(0.20F, 0.14F, 0.02F),
                        new Vector3f(-0.022F, -0.015F, -1.0F).normalize(),
                        resolveTaskLightRange(key, isRed, auxBoost),
                        resolveTaskLightPower(key, isRed, auxBoost),
                        isRed ? RED_TINT : WHITE_TINT
                ));
            }
        }

        // 2) 视野内已渲染的第三人称玩家与假人：直接使用模型灯口实时捕获的 3D 坐标与朝向
        for (SpotBeam captured : CAPTURED_MODEL_BEAMS) {
            if (beams.size() >= MAX_LIGHTS) {
                break;
            }
            beams.add(captured);
        }

        // 3) 视野外/背对摄像机被视锥剔除的玩家与假人：用世界坐标兜底保留其投射在地面的光斑
        Vec3 camPos = cam.getPosition();
        for (Player other : mc.level.players()) {
            if (beams.size() >= MAX_LIGHTS) {
                break;
            }
            if (other == localPlayer || CAPTURED_ENTITY_IDS.contains(other.getId()) || other.distanceToSqr(camPos) > 40.0D * 40.0D) {
                continue;
            }
            ItemStack otherHelmet = ArmorSlotHelper.getEquippedHelmet(other);
            if (isValidActiveTaskLight(otherHelmet)) {
                addWorldEntityBeamsFallback(beams, other, otherHelmet, cam, pt);
            }
        }
        AABB box = new AABB(camPos, camPos).inflate(40.0D);
        for (BallisticDummyEntity dummy : mc.level.getEntitiesOfClass(BallisticDummyEntity.class, box)) {
            if (beams.size() >= MAX_LIGHTS) {
                break;
            }
            if (CAPTURED_ENTITY_IDS.contains(dummy.getId())) {
                continue;
            }
            ItemStack dummyHelmet = dummy.getVisualHelmetStack();
            if (isValidActiveTaskLight(dummyHelmet)) {
                addWorldEntityBeamsFallback(beams, dummy, dummyHelmet, cam, pt);
            }
        }
        return beams;
    }

    private static void addWorldEntityBeamsFallback(List<SpotBeam> beams, LivingEntity entity, ItemStack helmet, Camera cam, float pt) {
        boolean leftOn = HelmetStorage.isRailTaskLightActive(helmet, false);
        boolean rightOn = HelmetStorage.isRailTaskLightActive(helmet, true);
        if (!leftOn && !rightOn) {
            return;
        }
        Vec3 camPos = cam.getPosition();
        Vec3 headLook = Vec3.directionFromRotation(entity.getXRot() + 7.0F, entity.getViewYRot(pt));
        Vec3 worldUp = new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 headRight = headLook.cross(worldUp);
        headRight = headRight.lengthSqr() > 1.0e-5D ? headRight.normalize() : new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 headUp = headRight.cross(headLook).normalize();

        float yRad = (float) Math.toRadians(cam.getYRot() + 180.0F);
        float xRad = (float) Math.toRadians(cam.getXRot());
        Vector3f dirView = new Vector3f((float) headLook.x, (float) headLook.y, (float) headLook.z).rotateY(yRad).rotateX(xRad).normalize();

        for (int pass = 0; pass < 2; pass++) {
            boolean isRight = pass == 1;
            if ((isRight && !rightOn) || (!isRight && !leftOn) || beams.size() >= MAX_LIGHTS) {
                continue;
            }
            int mode = HelmetStorage.getRailTaskLightMode(helmet, isRight);
            boolean isRed = mode == HelmetStorage.TASK_LIGHT_MODE_RED;
            double sideOffset = isRight ? -0.3375D : 0.3375D;
            double upOffset = entity instanceof BallisticDummyEntity ? 0.16D : 0.24D;
            Vec3 lensWorld = entity.getEyePosition(pt)
                    .add(headUp.scale(upOffset))
                    .add(headLook.scale(0.22D))
                    .add(headRight.scale(sideOffset));

            boolean auxBoost = HelmetStorage.isAuxPowerActive(helmet);
            String key = getRailModelKey(helmet, isRight);
            float baseRange = resolveTaskLightRange(key, isRed, auxBoost);
            float maxRange = baseRange;
            BlockHitResult hit = entity.level().clip(new ClipContext(
                    lensWorld,
                    lensWorld.add(headLook.scale(baseRange)),
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    entity
            ));
            if (hit.getType() == HitResult.Type.BLOCK) {
                maxRange = Math.max(1.0F, (float) hit.getLocation().distanceTo(lensWorld) + 0.35F);
            }

            Vec3 rel = lensWorld.subtract(camPos);
            Vector3f originView = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z).rotateY(yRad).rotateX(xRad);
            beams.add(createSpotBeam(originView, new Vector3f(dirView), isRed, maxRange, auxBoost ? 1.15F : 1.0F));
        }
    }

    private static String getRailModelKey(ItemStack helmet, boolean rightRail) {
        ItemStack mod = HelmetStorage.getModule(helmet, rightRail ? HelmetStorage.SLOT_RIGHT_RAIL : HelmetStorage.SLOT_LEFT_RAIL);
        return (mod.getItem() instanceof HelmetModuleItem item) ? item.getModelKey() : "helmet_mod_task_light";
    }

    private static float resolveTaskLightRange(String modelKey, boolean isRed, boolean auxBoost) {
        return com.taczbastion.item.HelmetModuleSpec.taskLightBeamOf(modelKey).resolveRange(isRed, auxBoost);
    }

    private static float resolveTaskLightPower(String modelKey, boolean isRed, boolean auxBoost) {
        return com.taczbastion.item.HelmetModuleSpec.taskLightBeamOf(modelKey).resolvePower(isRed, auxBoost);
    }

    private static SpotBeam createSpotBeam(Vector3f originView, Vector3f dirView, boolean isRed, float maxRange) {
        return createSpotBeam(originView, dirView, isRed, maxRange, 1.0F);
    }

    private static SpotBeam createSpotBeam(Vector3f originView, Vector3f dirView, boolean isRed, float maxRange, float rangeScale) {
        float clampedRange = isRed ? Math.min(maxRange, 7.5F * rangeScale) : Math.min(maxRange, 18.0F * rangeScale);
        return new SpotBeam(
                originView,
                dirView,
                clampedRange,
                isRed ? 0.55F : 0.95F,
                isRed ? RED_TINT : WHITE_TINT
        );
    }

    private static boolean isValidActiveTaskLight(ItemStack helmet) {
        return helmet.getItem() instanceof TacticalHelmetItem th
                && th.supportsRailModules()
                && (HelmetStorage.isRailTaskLightPowered(helmet, false)
                        || HelmetStorage.isRailTaskLightPowered(helmet, true));
    }

    public static BastionConfig.TaskLightVolumetricQuality resolveVolumetricQuality() {
        BastionConfig.TaskLightVolumetricQuality configured = BastionConfig.TASK_LIGHT_VOLUMETRIC_QUALITY.get();
        return configured == BastionConfig.TaskLightVolumetricQuality.AUTO ? getDetectedAutoQuality() : configured;
    }

    public static BastionConfig.TaskLightVolumetricQuality getDetectedAutoQuality() {
        if (detectedAutoQuality != null) {
            return detectedAutoQuality;
        }
        String renderer = "";
        String vendor = "";
        try {
            if (RenderSystem.isOnRenderThread()) {
                renderer = GL11.glGetString(GL11.GL_RENDERER);
                vendor = GL11.glGetString(GL11.GL_VENDOR);
            }
        } catch (Throwable ignored) {
        }
        detectedAutoQuality = detectRecommendedQuality(renderer, vendor);
        return detectedAutoQuality;
    }

    private static BastionConfig.TaskLightVolumetricQuality detectRecommendedQuality(String rendererRaw, String vendorRaw) {
        String r = rendererRaw == null ? "" : rendererRaw.toLowerCase(Locale.ROOT);
        String v = vendorRaw == null ? "" : vendorRaw.toLowerCase(Locale.ROOT);
        if (r.isEmpty()) {
            return BastionConfig.TaskLightVolumetricQuality.MEDIUM;
        }
        // 软件渲染器 / 集显 / 核显 / 入门老卡 -> LOW (8 步)
        if (r.contains("llvmpipe") || r.contains("swiftshader") || r.contains("microsoft basic")
                || r.contains("uhd graphics") || r.contains("hd graphics") || r.contains("iris")
                || (v.contains("intel") && !r.contains("arc"))
                || r.contains("radeon(tm) graphics") || r.contains("vega")
                || r.contains("mx1") || r.contains("mx2") || r.contains("mx3") || r.contains("mx4") || r.contains("mx5")
                || r.contains("gt ") || r.contains("gtx 6") || r.contains("gtx 7") || r.contains("gtx 950")
                || r.contains("gtx 960") || r.contains("gtx 1050")
                || r.contains("rx 550") || r.contains("rx 560")) {
            return BastionConfig.TaskLightVolumetricQuality.LOW;
        }
        // 入门/甜品中端独显 (如 GTX 1060/1650/1660, RTX 2050/3050, RX 570-590/6400-6500, Apple M, Arc 核显) -> MEDIUM (14 步)
        if (r.contains("gtx 1060") || r.contains("gtx 1650") || r.contains("gtx 1660")
                || r.contains("rtx 2050") || r.contains("rtx 3050")
                || r.contains("rx 570") || r.contains("rx 580") || r.contains("rx 590")
                || r.contains("rx 5500") || r.contains("rx 6400") || r.contains("rx 6500")
                || r.contains("apple m") || r.contains("arc(tm) graphics") || r.contains("arc a3")) {
            return BastionConfig.TaskLightVolumetricQuality.MEDIUM;
        }
        // RTX 2060+/3060+/40xx/50xx、GTX 1070+/970+、RX 5600+/6600+/7xxx/9xxx、Arc A5+/B5+ -> HIGH (28 步)
        if (r.contains("rtx ") || r.contains("gtx 1070") || r.contains("gtx 1080")
                || r.contains("gtx 970") || r.contains("gtx 980")
                || r.contains("rx 5600") || r.contains("rx 5700")
                || r.contains("rx 66") || r.contains("rx 67") || r.contains("rx 68") || r.contains("rx 69")
                || r.contains("rx 7") || r.contains("rx 9")
                || r.contains("arc a5") || r.contains("arc a7") || r.contains("arc b")) {
            return BastionConfig.TaskLightVolumetricQuality.HIGH;
        }
        return BastionConfig.TaskLightVolumetricQuality.MEDIUM;
    }
}
