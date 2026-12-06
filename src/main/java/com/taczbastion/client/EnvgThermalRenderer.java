package com.taczbastion.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.tacz.guns.util.ThermalImagingHelper;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import java.util.HashMap;
import java.util.Map;

/**
 * AN/PSQ-42 (ENVG-B) 3D 热成像融合渲染器：
 * - 复用 TACZ 原生 ThermalImagingHelper.isHeatSource(entity) 判定热源实体；
 * - 按 RenderType 分组收集实体真实 3D 顶点与 UV，通过 envg_thermal_mask 着色器剔除透明外层像素
 *   （避免僵尸/人形外层帽兜导致头部放大一圈），并绑定主场景深度缓冲实现精确遮挡。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class EnvgThermalRenderer {
    private static final int MAX_BUILDERS = 64;
    private static final int IDLE_RELEASE_FRAMES = 200;

    private static final Map<RenderType, BufferBuilder> BUILDERS = new HashMap<>();
    private static final Map<RenderType, BufferBuilder> ACTIVE = new HashMap<>();
    private static ShaderInstance thermalMaskShader;
    private static TextureTarget thermalTarget;
    private static TextureTarget worldDepthTarget;
    private static TextureTarget handDepthTarget;
    private static boolean collecting = false;
    private static boolean ready = false;
    private static boolean worldDepthReady = false;
    private static boolean handDepthReady = false;
    private static int idleFrames = 0;

    private EnvgThermalRenderer() {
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
        for (BufferBuilder builder : ACTIVE.values()) {
            if (builder.building()) {
                builder.end().release();
            }
        }
        ACTIVE.clear();
        for (BufferBuilder builder : BUILDERS.values()) {
            if (builder.building()) {
                builder.end().release();
            }
        }
        BUILDERS.clear();
        collecting = false;
        ready = false;
        worldDepthReady = false;
        handDepthReady = false;
        idleFrames = 0;
        if (thermalTarget != null) {
            thermalTarget.destroyBuffers();
            thermalTarget = null;
        }
        if (worldDepthTarget != null) {
            worldDepthTarget.destroyBuffers();
            worldDepthTarget = null;
        }
        if (handDepthTarget != null) {
            handDepthTarget.destroyBuffers();
            handDepthTarget = null;
        }
    }

    public static void setShader(ShaderInstance shader) {
        thermalMaskShader = shader;
    }

    public static void beginFrame() {
        for (BufferBuilder builder : ACTIVE.values()) {
            if (builder.building()) {
                builder.end().release();
            }
        }
        ACTIVE.clear();
        collecting = isActive();
        ready = false;
        worldDepthReady = false;
        handDepthReady = false;
        if (collecting) {
            idleFrames = 0;
        } else if (++idleFrames > IDLE_RELEASE_FRAMES) {
            releaseResources();
        }
    }

    public static boolean isActive() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || thermalMaskShader == null || !NvgPhosphorRenderer.isShaderAvailable()) {
            return false;
        }
        if (!mc.options.getCameraType().isFirstPerson() || mc.options.hideGui) {
            return false;
        }
        if (NvgClientHandler.getEffectiveNvgIntensity() <= 0.15F) {
            return false;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        String nvgKey = HelmetStorage.getEquippedNvgKey(helmet);
        return nvgKey != null && NvgOpticsProfile.of(nvgKey).isThermalFusion();
    }

    public static boolean isReady() {
        return ready && thermalTarget != null;
    }

    public static int getThermalTextureId(int fallbackTexId) {
        return isReady() ? thermalTarget.getColorTextureId() : fallbackTexId;
    }

    public static MultiBufferSource wrap(MultiBufferSource source, Entity entity) {
        if (!collecting || entity == null) {
            return source;
        }
        Minecraft mc = Minecraft.getInstance();
        if (entity == mc.getCameraEntity() || entity.isInvisible() || !ThermalImagingHelper.isHeatSource(entity)) {
            return source;
        }
        // 多光谱抗红外烟雾遮断热成像目标轮廓，普通战术烟雾仍可被热成像穿透
        if (mc.level != null && mc.player != null
                && com.taczbastion.blast.TacticalSmokeCloudEntity.isLineBlockedByIrSmoke(
                        mc.level, mc.player.getEyePosition(), entity.getBoundingBox().getCenter())) {
            return source;
        }
        return renderType -> {
            VertexConsumer original = source.getBuffer(renderType);
            if (renderType.format() != DefaultVertexFormat.NEW_ENTITY
                    || renderType.mode() != VertexFormat.Mode.QUADS
                    || renderType.isOutline()) {
                return original;
            }
            String rtName = renderType.toString();
            if (rtName.contains("shadow") || rtName.contains("armor_glint") || rtName.contains("entity_glint")) {
                return original;
            }
            BufferBuilder builder = ACTIVE.get(renderType);
            if (builder == null) {
                builder = BUILDERS.get(renderType);
                if (builder == null) {
                    if (BUILDERS.size() >= MAX_BUILDERS) {
                        return original;
                    }
                    builder = new BufferBuilder(4096);
                    BUILDERS.put(renderType, builder);
                }
                if (!builder.building()) {
                    builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
                }
                ACTIVE.put(renderType, builder);
            }
            return new ThermalTeeConsumer(original, builder, 255, 255, 255, 255);
        };
    }

    public static void captureWorldDepthBeforeHand() {
        worldDepthReady = false;
        handDepthReady = false;
        if (!isReady()) {
            return;
        }
        worldDepthTarget = copyMainDepthTo(worldDepthTarget);
        worldDepthReady = worldDepthTarget != null;
    }

    public static void captureHandDepthAfterHand() {
        handDepthReady = false;
        if (!isReady() || !worldDepthReady) {
            return;
        }
        handDepthTarget = copyMainDepthTo(handDepthTarget);
        handDepthReady = handDepthTarget != null;
    }

    private static TextureTarget copyMainDepthTo(TextureTarget target) {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget mainTarget = mc.getMainRenderTarget();
        int width = mainTarget.width;
        int height = mainTarget.height;
        if (width <= 0 || height <= 0) {
            return target;
        }
        if (target == null
                || target.width != width
                || target.height != height
                || target.isStencilEnabled() != mainTarget.isStencilEnabled()) {
            if (target != null) {
                target.destroyBuffers();
            }
            target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
            if (mainTarget.isStencilEnabled()) {
                target.enableStencil();
                target.resize(width, height, Minecraft.ON_OSX);
            }
            int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            int prevBinding2D = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            try {
                GlStateManager._bindTexture(target.getDepthTextureId());
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            } finally {
                GlStateManager._activeTexture(GL13.GL_TEXTURE0);
                GlStateManager._bindTexture(prevBinding2D);
                GlStateManager._activeTexture(prevActiveTex);
            }
        }
        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, target.frameBufferId);
            GL30.glBlitFramebuffer(
                    0, 0, width, height,
                    0, 0, width, height,
                    GL11.GL_DEPTH_BUFFER_BIT,
                    GL11.GL_NEAREST
            );
        } finally {
            mainTarget.bindWrite(false);
        }
        return target;
    }

    public static boolean hasDepthPair() {
        return worldDepthReady && handDepthReady && worldDepthTarget != null && handDepthTarget != null;
    }

    public static int getWorldDepthTextureId(int fallbackTexId) {
        return hasDepthPair() ? worldDepthTarget.getDepthTextureId() : fallbackTexId;
    }

    public static int getHandDepthTextureId(int fallbackTexId) {
        return hasDepthPair() ? handDepthTarget.getDepthTextureId() : fallbackTexId;
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !collecting) {
            return;
        }
        collecting = false;
        if (ACTIVE.isEmpty() || thermalMaskShader == null) {
            ACTIVE.clear();
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        RenderTarget mainTarget = mc.getMainRenderTarget();
        int width = mainTarget.width;
        int height = mainTarget.height;
        if (width <= 0 || height <= 0) {
            beginFrame();
            return;
        }

        if (thermalTarget == null || thermalTarget.width != width || thermalTarget.height != height) {
            if (thermalTarget != null) {
                thermalTarget.destroyBuffers();
            }
            thermalTarget = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        }

        Matrix4f oldMv = new Matrix4f(RenderSystem.getModelViewMatrix());
        Matrix4f oldProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        boolean depthAttached = false;
        try {
            thermalTarget.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
            thermalTarget.clear(Minecraft.ON_OSX);
            thermalTarget.bindWrite(true);

            GL30.glFramebufferTexture2D(
                    GL30.GL_FRAMEBUFFER,
                    GL30.GL_DEPTH_ATTACHMENT,
                    GL11.GL_TEXTURE_2D,
                    mainTarget.getDepthTextureId(),
                    0
            );
            depthAttached = true;

            RenderSystem.getModelViewMatrix().set(event.getPoseStack().last().pose());
            RenderSystem.getProjectionMatrix().set(event.getProjectionMatrix());
            RenderSystem.applyModelViewMatrix();

            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
            GL11.glPolygonOffset(-2.0F, -2.0F);

            for (Map.Entry<RenderType, BufferBuilder> entry : ACTIVE.entrySet()) {
                BufferBuilder builder = entry.getValue();
                if (!builder.building()) {
                    continue;
                }
                BufferBuilder.RenderedBuffer rendered = builder.end();
                if (rendered.isEmpty()) {
                    rendered.release();
                    continue;
                }
                RenderType rt = entry.getKey();
                boolean rtSetup = false;
                boolean drawn = false;
                try {
                    rt.setupRenderState();
                    rtSetup = true;
                    thermalTarget.bindWrite(true);
                    RenderSystem.disableBlend();
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthFunc(GL11.GL_LEQUAL);
                    RenderSystem.depthMask(false);
                    GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
                    GL11.glPolygonOffset(-2.0F, -2.0F);
                    RenderSystem.setShader(() -> thermalMaskShader);
                    BufferUploader.drawWithShader(rendered);
                    drawn = true;
                } finally {
                    try {
                        if (!drawn) {
                            rendered.release();
                        }
                    } finally {
                        if (rtSetup) {
                            rt.clearRenderState();
                        }
                    }
                }
            }
            ready = true;
        } finally {
            for (BufferBuilder builder : ACTIVE.values()) {
                if (builder.building()) {
                    builder.end().release();
                }
            }
            ACTIVE.clear();
            GL11.glPolygonOffset(0.0F, 0.0F);
            GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
            RenderSystem.depthMask(true);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            if (depthAttached && thermalTarget != null) {
                thermalTarget.bindWrite(false);
                GL30.glFramebufferTexture2D(
                        GL30.GL_FRAMEBUFFER,
                        GL30.GL_DEPTH_ATTACHMENT,
                        GL11.GL_TEXTURE_2D,
                        0,
                        0
                );
            }
            RenderSystem.getModelViewMatrix().set(oldMv);
            RenderSystem.getProjectionMatrix().set(oldProj);
            RenderSystem.applyModelViewMatrix();
            mainTarget.bindWrite(false);
        }
    }

    private static final class ThermalTeeConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private final BufferBuilder thermal;
        private final int r, g, b;
        private int va = 255;
        private float vx, vy, vz, vu, vv;
        private boolean hasPos = false;

        private ThermalTeeConsumer(VertexConsumer delegate, BufferBuilder thermal, int r, int g, int b, int a) {
            this.delegate = delegate;
            this.thermal = thermal;
            this.r = r;
            this.g = g;
            this.b = b;
            this.va = a;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            this.vx = (float) x;
            this.vy = (float) y;
            this.vz = (float) z;
            this.vu = 0.0F;
            this.vv = 0.0F;
            this.va = 255;
            this.hasPos = true;
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            this.va = a;
            delegate.color(r, g, b, a);
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            this.vu = u;
            this.vv = v;
            delegate.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            delegate.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            delegate.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            delegate.normal(x, y, z);
            return this;
        }

        @Override
        public void endVertex() {
            delegate.endVertex();
            if (hasPos) {
                thermal.vertex(vx, vy, vz).color(r, g, b, va).uv(vu, vv).endVertex();
                hasPos = false;
            }
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
            delegate.defaultColor(r, g, b, a);
        }

        @Override
        public void unsetDefaultColor() {
            delegate.unsetDefaultColor();
        }
    }
}
