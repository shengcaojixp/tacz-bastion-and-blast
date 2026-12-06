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
import com.taczbastion.TaczBastionMod;
import com.taczbastion.client.blast.BlastClientEffects;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/**
 * 夜视仪真实像增强管后处理着色器渲染器：
 * - 在 GUI 阶段最前端（3D 世界与第一人称手臂/枪械均已绘制完毕、HUD 与背包界面尚未绘制前）执行全屏 P43 绿磷 / P45 白磷转换；
 * - 确保第一人称手臂/武器也一并受目镜圆孔遮罩与单色磷光处理，不再浮在黑圈外。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class NvgPhosphorRenderer {
    private static final int IDLE_RELEASE_FRAMES = 200;
    private static final long START_MS = System.currentTimeMillis();
    private static ShaderInstance phosphorShader;
    private static RenderTarget colorCopyTarget;
    private static boolean usedThisFrame = false;
    private static int idleFrames = 0;

    private NvgPhosphorRenderer() {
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

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (usedThisFrame) {
            idleFrames = 0;
            usedThisFrame = false;
        } else if (colorCopyTarget != null && ++idleFrames > IDLE_RELEASE_FRAMES) {
            releaseResources();
        }
    }

    public static void releaseResources() {
        usedThisFrame = false;
        idleFrames = 0;
        if (colorCopyTarget != null) {
            colorCopyTarget.destroyBuffers();
            colorCopyTarget = null;
        }
    }

    public static void setShader(ShaderInstance shader) {
        phosphorShader = shader;
    }

    public static boolean isShaderAvailable() {
        return phosphorShader != null && !TaskLightSpotlightRenderer.isOculusShaderActive();
    }

    public static boolean isActiveFor(Player player) {
        if (player == null || !isShaderAvailable()) {
            return false;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        return HelmetStorage.getEquippedNvgKey(helmet) != null;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() != VanillaGuiOverlay.VIGNETTE.type() || !isShaderAvailable()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        float intensity = NvgClientHandler.getEffectiveNvgIntensity();
        if (player == null || mc.level == null || mc.options.hideGui || intensity <= 0.01F || !isActiveFor(player)) {
            return;
        }
        event.getGuiGraphics().flush();
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        NvgOpticsProfile profile = NvgOpticsProfile.of(HelmetStorage.getEquippedNvgKey(helmet));
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();

        RenderTarget mainTarget = mc.getMainRenderTarget();
        int width = mainTarget.width;
        int height = mainTarget.height;
        if (width <= 0 || height <= 0) {
            return;
        }
        usedThisFrame = true;
        if (colorCopyTarget == null || colorCopyTarget.width != width || colorCopyTarget.height != height) {
            if (colorCopyTarget != null) {
                colorCopyTarget.destroyBuffers();
            }
            colorCopyTarget = new TextureTarget(width, height, false, Minecraft.ON_OSX);
            int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            int prevBinding2D = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            try {
                GlStateManager._bindTexture(colorCopyTarget.getColorTextureId());
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            } finally {
                GlStateManager._activeTexture(GL13.GL_TEXTURE0);
                GlStateManager._bindTexture(prevBinding2D);
                GlStateManager._activeTexture(prevActiveTex);
            }
        }

        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, colorCopyTarget.frameBufferId);
            GL30.glBlitFramebuffer(
                    0, 0, width, height,
                    0, 0, width, height,
                    GL11.GL_COLOR_BUFFER_BIT,
                    GL11.GL_NEAREST
            );
        } finally {
            mainTarget.bindWrite(false);
        }

        // 生成 GPU Mipmap 供着色器硬件降采样测光（消除沙子等高颗粒亮方块的抖动闪烁）
        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        int prevBinding2D = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GlStateManager._bindTexture(colorCopyTarget.getColorTextureId());
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        } finally {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(prevBinding2D);
            GlStateManager._activeTexture(prevActiveTex);
        }

        phosphorShader.setSampler("DiffuseSampler", colorCopyTarget.getColorTextureId());
        String eqNvgKey = HelmetStorage.getEquippedNvgKey(helmet);
        boolean thermalActive = eqNvgKey != null && NvgOpticsProfile.of(eqNvgKey).isThermalFusion()
                && EnvgThermalRenderer.isReady()
                && EnvgThermalRenderer.hasDepthPair();
        phosphorShader.setSampler("ThermalSampler", EnvgThermalRenderer.getThermalTextureId(colorCopyTarget.getColorTextureId()));
        phosphorShader.setSampler("HandDepthSampler", EnvgThermalRenderer.getHandDepthTextureId(colorCopyTarget.getColorTextureId()));
        phosphorShader.setSampler("WorldDepthSampler", EnvgThermalRenderer.getWorldDepthTextureId(colorCopyTarget.getColorTextureId()));
        if (phosphorShader.getUniform("ThermalFusion") != null) {
            float flashAlpha = BlastClientEffects.getFlashAlpha();
            float flashSuppress = 1.0F - Mth.clamp((flashAlpha - 0.25F) / 0.50F, 0.0F, 1.0F);
            phosphorShader.getUniform("ThermalFusion").set(thermalActive ? flashSuppress : 0.0F);
        }
        if (phosphorShader.getUniform("Aspect") != null) {
            phosphorShader.getUniform("Aspect").set((float) width / (float) height);
        }
        if (phosphorShader.getUniform("Intensity") != null) {
            phosphorShader.getUniform("Intensity").set(intensity);
        }
        if (phosphorShader.getUniform("Time") != null) {
            phosphorShader.getUniform("Time").set((System.currentTimeMillis() - START_MS) / 1000.0F);
        }
        if (phosphorShader.getUniform("BootBloom") != null) {
            float flashOverexp = com.taczbastion.client.blast.BlastClientEffects.getNvgFlashOverexposure();
            float combinedBloom = Math.min(2.5F, NvgClientHandler.getNvgBootBloom() + flashOverexp * 1.55F);
            phosphorShader.getUniform("BootBloom").set(combinedBloom);
        }
        if (phosphorShader.getUniform("PhosphorType") != null) {
            phosphorShader.getUniform("PhosphorType").set(profile.phosphor().shaderValue());
        }
        if (phosphorShader.getUniform("TubeShape") != null) {
            phosphorShader.getUniform("TubeShape").set(profile.resolveShaderTubeShape(firstPerson));
        }
        if (phosphorShader.getUniform("TexelSize") != null) {
            phosphorShader.getUniform("TexelSize").set(1.0F / width, 1.0F / height);
        }
        if (phosphorShader.getUniform("GrainScale") != null) {
            float grainScale = profile.resolveGrainScale(HelmetStorage.isAuxPowerActive(helmet));
            phosphorShader.getUniform("GrainScale").set(grainScale);
        }

        try {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableBlend();
            RenderSystem.setShader(() -> phosphorShader);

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
            RenderSystem.enableBlend();
            RenderSystem.depthMask(true);
            RenderSystem.disableDepthTest();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }
}
