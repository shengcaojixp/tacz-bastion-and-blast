package com.taczbastion.client.blast;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 爆破客户端镜头反馈控制器：
 * - 负责爆破随机镜头震荡、定向冲击波三轴掀仰/FOV 脉冲、四边瞬时压迫晕影；
 * - 负责催泪/毒气刺激引发的咳嗽三轴抽动与回弹衰减。
 */
final class BlastCameraFeedback {
    private static float cameraShakeAmp = 0.0F;
    private static float cameraShakeDecay = 0.84F;
    private static long shakeSeedMs = 0L;

    private static float shockPunchPitch = 0.0F;
    private static float shockPunchYaw = 0.0F;
    private static float shockPunchRoll = 0.0F;
    private static float shockFovKick = 0.0F;
    private static float shockEdgePulse = 0.0F;

    private static float coughJerkPitch = 0.0F;
    private static float coughJerkYaw = 0.0F;
    private static float coughJerkRoll = 0.0F;

    private BlastCameraFeedback() {
    }

    static float computeExplosionLocalIntensity(double dist, float rawIntensityOrRadius, boolean thermobaric) {
        if (rawIntensityOrRadius > 1.5F) {
            float shockRange = Math.max(20.0F, rawIntensityOrRadius * (thermobaric ? 4.6F : 3.4F));
            float linear = Mth.clamp(1.0F - (float) (dist / shockRange), 0.0F, 1.0F);
            return linear * linear;
        } else {
            float distFade = Mth.clamp(1.0F - (float) (dist / 45.0D), 0.0F, 1.0F);
            return Mth.clamp(rawIntensityOrRadius, 0.0F, 1.5F) * distFade;
        }
    }

    static void triggerCameraShake(float amp, float decay) {
        if (amp > cameraShakeAmp) {
            cameraShakeAmp = amp;
            cameraShakeDecay = decay;
            shakeSeedMs = System.currentTimeMillis();
        } else {
            cameraShakeAmp = Math.min(8.5F, cameraShakeAmp + amp * 0.35F);
        }
    }

    static void applyExplosionShockwave(
            Player player,
            Vec3 eyePos,
            double x,
            double z,
            float localIntensity,
            boolean thermobaric,
            float occlusion
    ) {
        float shakeScale = thermobaric ? 7.0F : 4.8F;
        triggerCameraShake(Mth.clamp(localIntensity * shakeScale, 0.18F, thermobaric ? 8.0F : 5.8F), thermobaric ? 0.88F : 0.84F);

        if (localIntensity > 0.06F) {
            Vec3 awayHoriz = new Vec3(eyePos.x - x, 0.0D, eyePos.z - z);
            Vec3 look = player.getLookAngle();
            Vec3 forwardHoriz = new Vec3(look.x, 0.0D, look.z);
            float frontDot = 0.0F;
            float sideDot = 0.0F;
            if (awayHoriz.lengthSqr() > 1.0E-4D && forwardHoriz.lengthSqr() > 1.0E-4D) {
                Vec3 awayNorm = awayHoriz.normalize();
                Vec3 fwdNorm = forwardHoriz.normalize();
                Vec3 rightNorm = new Vec3(-fwdNorm.z, 0.0D, fwdNorm.x);
                frontDot = (float) Mth.clamp(awayNorm.dot(fwdNorm), -1.0D, 1.0D);
                sideDot = (float) Mth.clamp(awayNorm.dot(rightNorm), -1.0D, 1.0D);
            }
            float wallDamp = Mth.lerp(occlusion, 1.0F, 0.52F);
            float punchScale = Mth.clamp(localIntensity * (thermobaric ? 1.35F : 1.0F) * wallDamp, 0.0F, 1.35F);
            shockPunchPitch = Mth.clamp(shockPunchPitch + (-2.8F + frontDot * 3.6F) * punchScale, -9.5F, 8.5F);
            shockPunchRoll = Mth.clamp(shockPunchRoll + sideDot * 7.8F * punchScale, -11.0F, 11.0F);
            shockPunchYaw = Mth.clamp(shockPunchYaw + sideDot * 4.2F * punchScale, -6.5F, 6.5F);
            shockFovKick = Math.max(shockFovKick, Mth.clamp(punchScale * (thermobaric ? 0.15F : 0.105F), 0.0F, 0.16F));
            shockEdgePulse = Math.max(shockEdgePulse, Mth.clamp(punchScale * (thermobaric ? 0.46F : 0.34F), 0.0F, 0.48F));
        }
    }

    static void addCoughJerk(float pitchDelta, float yawDelta, float rollDelta) {
        coughJerkPitch += pitchDelta;
        coughJerkYaw += yawDelta;
        coughJerkRoll += rollDelta;
    }

    static float getCameraShakePitch() {
        float blast = 0.0F;
        if (cameraShakeAmp > 0.015F) {
            float t = (System.currentTimeMillis() - shakeSeedMs) / 1000.0F;
            blast = cameraShakeAmp * (Mth.sin(t * 42.0F) * 0.65F + Mth.cos(t * 67.0F) * 0.35F);
        }
        return blast + shockPunchPitch + coughJerkPitch;
    }

    static float getCameraShakeYaw() {
        float blast = 0.0F;
        if (cameraShakeAmp > 0.015F) {
            float t = (System.currentTimeMillis() - shakeSeedMs) / 1000.0F;
            blast = cameraShakeAmp * 0.45F * (Mth.sin(t * 31.0F + 0.7F) * 0.60F + Mth.cos(t * 53.0F) * 0.40F);
        }
        return blast + shockPunchYaw + coughJerkYaw;
    }

    static float getCameraShakeRoll() {
        float blast = 0.0F;
        if (cameraShakeAmp > 0.015F) {
            float t = (System.currentTimeMillis() - shakeSeedMs) / 1000.0F;
            blast = cameraShakeAmp * 0.85F * (Mth.cos(t * 36.0F + 1.1F) * 0.60F + Mth.sin(t * 59.0F) * 0.40F);
        }
        return blast + shockPunchRoll + coughJerkRoll;
    }

    static float getShockwaveFovModifier() {
        return 1.0F + shockFovKick;
    }

    static boolean hasShockEdgePulse() {
        return shockEdgePulse > 0.01F;
    }

    static void renderShockEdgeOverlay(GuiGraphics g, int w, int h) {
        // 3b) 爆炸气浪冲击波四边瞬时压迫晕影（中性淡灰白，低饱和防抢眼）
        if (shockEdgePulse > 0.01F) {
            int edgeAlpha = Mth.clamp(Math.round(shockEdgePulse * 170.0F), 0, 85);
            if (edgeAlpha > 1) {
                int edgeH = Math.max(20, h / 6);
                int edgeW = Math.max(24, w / 7);
                int col = (edgeAlpha << 24) | 0xE4EBF2;
                int clear = 0x00E4EBF2;
                g.fillGradient(0, 0, w, edgeH, col, clear);
                g.fillGradient(0, h - edgeH, w, h, clear, col);
                g.flush();
                drawHorizontalEdgeGradient(g, 0, 0, edgeW, h, col, clear);
                drawHorizontalEdgeGradient(g, w - edgeW, 0, w, h, clear, col);
            }
        }
    }

    static void tick() {
        // 7) 爆破镜头震荡、定向气压掀仰与咳嗽三轴抽动回弹
        if (cameraShakeAmp > 0.0F) {
            cameraShakeAmp *= cameraShakeDecay;
            if (cameraShakeAmp < 0.015F) {
                cameraShakeAmp = 0.0F;
            }
        }
        shockPunchPitch *= 0.75F;
        shockPunchYaw *= 0.75F;
        shockPunchRoll *= 0.75F;
        if (Math.abs(shockPunchPitch) < 0.02F) shockPunchPitch = 0.0F;
        if (Math.abs(shockPunchYaw) < 0.02F) shockPunchYaw = 0.0F;
        if (Math.abs(shockPunchRoll) < 0.02F) shockPunchRoll = 0.0F;
        shockFovKick *= 0.70F;
        if (shockFovKick < 0.001F) {
            shockFovKick = 0.0F;
        }
        if (shockEdgePulse > 0.0F) {
            shockEdgePulse = Math.max(0.0F, shockEdgePulse - 0.085F);
        }
        coughJerkPitch *= 0.72F;
        coughJerkYaw *= 0.72F;
        coughJerkRoll *= 0.72F;
        if (Math.abs(coughJerkPitch) < 0.02F) coughJerkPitch = 0.0F;
        if (Math.abs(coughJerkYaw) < 0.02F) coughJerkYaw = 0.0F;
        if (Math.abs(coughJerkRoll) < 0.02F) coughJerkRoll = 0.0F;
    }

    static void reset() {
        cameraShakeAmp = 0.0F;
        shockPunchPitch = 0.0F;
        shockPunchYaw = 0.0F;
        shockPunchRoll = 0.0F;
        shockFovKick = 0.0F;
        shockEdgePulse = 0.0F;
        coughJerkPitch = 0.0F;
        coughJerkYaw = 0.0F;
        coughJerkRoll = 0.0F;
    }

    private static void drawHorizontalEdgeGradient(GuiGraphics g, int x0, int y0, int x1, int y1, int leftCol, int rightCol) {
        if (x1 <= x0 || y1 <= y0) {
            return;
        }
        int lr = (leftCol >> 16) & 0xFF;
        int lg = (leftCol >> 8) & 0xFF;
        int lb = leftCol & 0xFF;
        int la = (leftCol >>> 24) & 0xFF;
        int rr = (rightCol >> 16) & 0xFF;
        int rg = (rightCol >> 8) & 0xFF;
        int rb = rightCol & 0xFF;
        int ra = (rightCol >>> 24) & 0xFF;

        Matrix4f mat = g.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        try {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            buf.vertex(mat, (float) x0, (float) y1, 0.0F).color(lr, lg, lb, la).endVertex();
            buf.vertex(mat, (float) x1, (float) y1, 0.0F).color(rr, rg, rb, ra).endVertex();
            buf.vertex(mat, (float) x1, (float) y0, 0.0F).color(rr, rg, rb, ra).endVertex();
            buf.vertex(mat, (float) x0, (float) y0, 0.0F).color(lr, lg, lb, la).endVertex();
            BufferUploader.drawWithShader(buf.end());
        } finally {
            if (buf.building()) {
                buf.discard();
            }
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.enableDepthTest();
        }
    }
}
