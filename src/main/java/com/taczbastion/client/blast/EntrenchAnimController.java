package com.taczbastion.client.blast;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.blast.EntrenchingShovelItem;
import com.taczbastion.client.model.BedrockModelManager;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;

/**
 * 第一人称工兵铲掩埋 / 起土露出动画控制器：
 * - 根据服务端同步的挖掘进度驱动三段式铲土动作与压实轻拍收尾；
 * - 全程在第一人称视口渲染 3D Bedrock 工兵铲与双手握持，配合轻微点头/倾侧镜头晃动。
 */
public final class EntrenchAnimController {
    private static final long STALE_TIMEOUT_MS = 450L;

    private static int activeTargetId = 0;
    private static int lastProgressTicks = 0;
    private static int totalTicks = 0;
    private static boolean unearthing = false;
    private static long lastUpdateMs = 0L;

    private EntrenchAnimController() {
    }

    public static void updateProgress(int targetEntityId, int progressTicks, int total, boolean isUnearthing) {
        if (total <= 0 || targetEntityId == 0) {
            clear();
            return;
        }
        activeTargetId = targetEntityId;
        lastProgressTicks = Math.max(0, progressTicks);
        totalTicks = Math.max(1, total);
        unearthing = isUnearthing;
        lastUpdateMs = Util.getMillis();
    }

    public static void clear() {
        activeTargetId = 0;
        lastProgressTicks = 0;
        totalTicks = 0;
        unearthing = false;
        lastUpdateMs = 0L;
    }

    public static boolean isAnimatingLocalFirstPerson() {
        if (activeTargetId == 0 || totalTicks <= 0) {
            return false;
        }
        if (Util.getMillis() - lastUpdateMs > STALE_TIMEOUT_MS) {
            clear();
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        return player != null
                && player.isAlive()
                && !player.isSpectator()
                && mc.screen == null
                && player.getMainHandItem().getItem() instanceof EntrenchingShovelItem;
    }

    public static float getSmoothedProgress() {
        if (totalTicks <= 0) {
            return 0.0F;
        }
        float elapsedTicks = (Util.getMillis() - lastUpdateMs) / 50.0F;
        float smoothTicks = lastProgressTicks + Mth.clamp(elapsedTicks, 0.0F, 1.8F);
        return Mth.clamp(smoothTicks / (float) totalTicks, 0.0F, 1.0F);
    }

    public static void applyCameraMotion(ViewportEvent.ComputeCameraAngles event) {
        if (!isAnimatingLocalFirstPerson()) {
            return;
        }
        float p = getSmoothedProgress();
        float env = Mth.sin(Mth.clamp(p / 0.96F, 0.0F, 1.0F) * Mth.PI);
        float strokeT = Mth.clamp((p - 0.08F) / 0.80F, 0.0F, 1.0F) * 3.0F;
        float strokeWave = Mth.sin(strokeT * Mth.PI * 2.0F);
        float patBump = !unearthing ? Mth.sin(Mth.clamp((p - 0.86F) / 0.14F, 0.0F, 1.0F) * Mth.PI) : 0.0F;

        float pitch = 2.6F * env + 1.25F * Math.max(0.0F, strokeWave) + 1.10F * patBump;
        float roll = 0.85F * strokeWave * env;
        event.setPitch(event.getPitch() + pitch);
        event.setRoll(event.getRoll() + roll);
    }

    public static void renderFirstPersonOverride(
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player
    ) {
        if (!isAnimatingLocalFirstPerson()) {
            return;
        }
        if (!(player.getMainHandItem().getItem() instanceof EntrenchingShovelItem etool)) {
            return;
        }
        BedrockModel shovelModel = BedrockModelManager.INSTANCE.getSharedModel(etool.getModelKey());
        if (shovelModel == null) {
            return;
        }
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(etool.getModelKey());

        float p = getSmoothedProgress();
        HumanoidArm mainArm = player.getMainArm();
        HumanoidArm offArm = mainArm.getOpposite();
        int dirSign = (mainArm == HumanoidArm.RIGHT) ? 1 : -1;

        float enter = smoothstep(0.00F, 0.12F, p);
        float exit = smoothstep(0.92F, 1.00F, p);
        float blend = enter * (1.0F - 0.65F * exit);

        // 三段连贯铲土周期（下插 -> 扭腕挑土覆盖/向外拨开 -> 回拉蓄力）
        float phase = Mth.clamp((p - 0.10F) / 0.78F, 0.0F, 0.999F) * 3.0F;
        float stroke = phase - (float) Math.floor(phase);
        float activeWindow = (p >= 0.10F && p <= 0.88F) ? 1.0F : 0.0F;

        float plunge = smoothstep(0.00F, 0.34F, stroke) * (1.0F - smoothstep(0.62F, 0.95F, stroke)) * activeWindow;
        float scoop = Mth.sin(Mth.clamp((stroke - 0.26F) / 0.56F, 0.0F, 1.0F) * Mth.PI) * activeWindow;
        float scoopSign = unearthing ? -1.0F : 1.0F;

        // 掩埋收尾时用铲面平拍一次土堆压实
        float pat = !unearthing ? Mth.sin(Mth.clamp((p - 0.86F) / 0.14F, 0.0F, 1.0F) * Mth.PI) : 0.0F;

        PoseStack poseStack = event.getPoseStack();

        // 1. 主手 + 工兵铲
        float sx = 0.50F - 0.16F * scoop * scoopSign - 0.10F * pat;
        float sy = -0.44F - 0.10F * blend - 0.18F * plunge + 0.08F * scoop - 0.14F * pat;
        float sz = -0.18F - 0.28F * plunge + 0.05F * scoop - 0.14F * pat;

        float xpDeg = -58.0F * blend - 26.0F * plunge + 16.0F * scoop - 22.0F * pat;
        float ypDeg = -18.0F * blend + 24.0F * scoop * scoopSign;
        float zpDeg = 16.0F * blend + 28.0F * scoop * scoopSign + 40.0F * pat;

        poseStack.pushPose();
        poseStack.translate(dirSign * sx, sy, sz);
        poseStack.mulPose(Axis.XP.rotationDegrees(xpDeg));
        poseStack.mulPose(Axis.YP.rotationDegrees(dirSign * ypDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(dirSign * zpDeg));

        poseStack.pushPose();
        poseStack.translate(dirSign * (5.0F / 16.0F), -2.0F / 16.0F, 0.0F);
        renderPlayerArm(poseStack, event, playerRenderer, player, mainArm);
        poseStack.popPose();

        // 锚定工兵铲在拳心握把处，铲刃斜向下前方切入地表
        poseStack.pushPose();
        poseStack.translate(-dirSign * 0.05F, 0.56F, 0.06F);
        poseStack.mulPose(Axis.XP.rotationDegrees(-xpDeg * 0.45F + 26.0F + 24.0F * plunge - 18.0F * pat));
        poseStack.mulPose(Axis.YP.rotationDegrees(dirSign * (12.0F + 18.0F * scoop * scoopSign)));
        poseStack.mulPose(Axis.ZP.rotationDegrees(dirSign * (-8.0F + 32.0F * pat)));
        poseStack.scale(0.96F, 0.96F, 0.96F);
        poseStack.translate(0.0F, -5.2F / 16.0F, 0.0F);
        shovelModel.renderToBuffer(
                poseStack,
                event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(texture)),
                event.getPackedLight(),
                OverlayTexture.NO_OVERLAY
        );
        poseStack.popPose();
        poseStack.popPose();

        // 2. 副手（协同扶握铲杆中段，增强工程作业发力感）
        float offDir = -dirSign;
        float ox = 0.54F - 0.16F * blend - 0.06F * scoop * scoopSign;
        float oy = -0.78F + 0.24F * blend - 0.12F * plunge + 0.06F * scoop;
        float oz = -0.22F - 0.18F * plunge;
        float oxp = -62.0F * blend - 16.0F * plunge;
        float ozp = 18.0F * blend + 10.0F * scoop * scoopSign;

        poseStack.pushPose();
        poseStack.translate(offDir * ox, oy, oz);
        poseStack.mulPose(Axis.XP.rotationDegrees(oxp));
        poseStack.mulPose(Axis.ZP.rotationDegrees(offDir * ozp));
        poseStack.translate(offDir * (5.0F / 16.0F), -2.0F / 16.0F, 0.0F);
        renderPlayerArm(poseStack, event, playerRenderer, player, offArm);
        poseStack.popPose();
    }

    private static void renderPlayerArm(
            PoseStack poseStack,
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player,
            HumanoidArm arm
    ) {
        if (arm == HumanoidArm.RIGHT) {
            playerRenderer.renderRightHand(poseStack, event.getMultiBufferSource(), event.getPackedLight(), player);
        } else {
            playerRenderer.renderLeftHand(poseStack, event.getMultiBufferSource(), event.getPackedLight(), player);
        }
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }
}
