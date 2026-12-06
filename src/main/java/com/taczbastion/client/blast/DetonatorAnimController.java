package com.taczbastion.client.blast;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.blast.BlastNetwork;
import com.taczbastion.blast.BlastSounds;
import com.taczbastion.blast.DetonatorItem;
import com.taczbastion.client.model.BedrockModelManager;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.joml.Quaternionf;

/**
 * 战术遥控起爆器第一人称按压与拉闸动画控制器：
 * - M57 捏发式无线起爆器（CoD / Squad 经典双捏动作）：抬手持握 → 拨开保险框 → 第 1 捏预紧 → 第 2 捏重按（与 6-tick 引爆对齐）→ 复位扣合；
 * - PM-4 电磁工程起爆器（双手摇柄充能 + 拍击柱塞动作）：主手举盒 + 副手飞速摇动发电机手柄 → 副手掌根重拍红色起爆柱塞（与 6-tick 引爆对齐）→ 回弹收手；
 * - 全程在 {@code finally} 内严格恢复共享 BedrockModel 骨骼初始位姿，绝不污染物品栏或第三人称模型。
 */
public final class DetonatorAnimController {
    private static byte activeAction = -1;
    private static boolean activePm4 = false;
    private static InteractionHand activeHand = InteractionHand.MAIN_HAND;
    private static long startMs = 0L;
    private static long durationMs = 0L;

    // 关键帧局部机械音效触发锁（每次播放仅触发一次）
    private static boolean sfxStep1Fired = false;
    private static boolean sfxStep2Fired = false;
    private static boolean sfxStep3Fired = false;

    private DetonatorAnimController() {
    }

    public static void trigger(byte action, boolean isPm4, byte handOrdinal) {
        activeAction = action;
        activePm4 = isPm4;
        activeHand = (handOrdinal == 1) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        startMs = Util.getMillis();
        sfxStep1Fired = false;
        sfxStep2Fired = false;
        sfxStep3Fired = false;

        if (isPm4) {
            durationMs = switch (action) {
                case BlastNetwork.DETONATOR_ANIM_FIRE -> 780L;
                case BlastNetwork.DETONATOR_ANIM_EMPTY -> 420L;
                default -> 280L;
            };
        } else {
            durationMs = switch (action) {
                case BlastNetwork.DETONATOR_ANIM_FIRE -> 700L;
                case BlastNetwork.DETONATOR_ANIM_EMPTY -> 360L;
                default -> 260L;
            };
        }
    }

    public static void clear() {
        activeAction = -1;
        startMs = 0L;
        durationMs = 0L;
        sfxStep1Fired = false;
        sfxStep2Fired = false;
        sfxStep3Fired = false;
    }

    public static boolean isAnimatingLocalFirstPerson() {
        if (activeAction < 0 || durationMs <= 0L) {
            return false;
        }
        long elapsed = Util.getMillis() - startMs;
        if (elapsed < 0L || elapsed >= durationMs) {
            clear();
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator() || mc.screen != null) {
            return false;
        }
        if (!(player.getItemInHand(activeHand).getItem() instanceof DetonatorItem det)) {
            clear();
            return false;
        }
        return (det.getStyle() == DetonatorItem.Style.PM4_ELECTRO) == activePm4;
    }

    private static float getProgress() {
        if (durationMs <= 0L) {
            return 1.0F;
        }
        return Mth.clamp((Util.getMillis() - startMs) / (float) durationMs, 0.0F, 1.0F);
    }

    public static void tickClient() {
        if (!isAnimatingLocalFirstPerson()) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            tickAudioCues(player, getProgress());
        }
    }

    public static void applyCameraMotion(ViewportEvent.ComputeCameraAngles event) {
        if (!isAnimatingLocalFirstPerson()) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        float p = getProgress();
        HumanoidArm arm = (activeHand == InteractionHand.MAIN_HAND)
                ? player.getMainArm()
                : player.getMainArm().getOpposite();
        int dirSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;

        float pitch = 0.0F;
        float roll = 0.0F;
        if (!activePm4) {
            if (activeAction == BlastNetwork.DETONATOR_ANIM_FIRE) {
                float click1 = pulse(p, 0.17F, 0.23F, 0.30F);
                float click2 = pulse(p, 0.33F, 0.40F, 0.49F);
                pitch = 0.55F * click1 + 1.15F * click2;
                roll = -dirSign * (0.45F * click1 + 0.85F * click2);
            } else if (activeAction == BlastNetwork.DETONATOR_ANIM_EMPTY) {
                float dry = pulse(p, 0.25F, 0.45F, 0.68F);
                roll = dirSign * 0.45F * Mth.sin(p * Mth.PI * 3.0F) * dry;
            }
        } else {
            if (activeAction == BlastNetwork.DETONATOR_ANIM_FIRE) {
                float crank = (p >= 0.14F && p <= 0.35F) ? Mth.sin((p - 0.14F) / 0.21F * Mth.PI * 4.0F) : 0.0F;
                float slam = pulse(p, 0.35F, 0.41F, 0.52F);
                pitch = 0.35F * crank + 1.45F * slam;
                roll = dirSign * (0.55F * crank + 1.15F * slam);
            } else if (activeAction == BlastNetwork.DETONATOR_ANIM_EMPTY) {
                float tap = pulse(p, 0.32F, 0.50F, 0.72F);
                pitch = 0.55F * tap;
            }
        }
        if (pitch != 0.0F) {
            event.setPitch(event.getPitch() + pitch);
        }
        if (roll != 0.0F) {
            event.setRoll(event.getRoll() + roll);
        }
    }

    public static void renderFirstPersonOverride(
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player
    ) {
        if (!isAnimatingLocalFirstPerson()) {
            return;
        }
        if (!(player.getItemInHand(activeHand).getItem() instanceof DetonatorItem det)) {
            return;
        }
        String modelKey = det.getModelKey();
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }
        event.setCanceled(true);
        if (event.getHand() != activeHand) {
            // PM-4 双手起爆与单手切姿期间抑制系统默认副手重复绘制
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);

        float p = getProgress();
        tickAudioCues(player, p);

        HumanoidArm holdArm = (activeHand == InteractionHand.MAIN_HAND)
                ? player.getMainArm()
                : player.getMainArm().getOpposite();
        HumanoidArm offArm = holdArm.getOpposite();
        int dirSign = (holdArm == HumanoidArm.RIGHT) ? 1 : -1;

        if (!activePm4) {
            renderM57FirstPerson(event, playerRenderer, player, model, texture, holdArm, dirSign, p);
        } else {
            renderPm4FirstPerson(event, playerRenderer, player, model, texture, holdArm, offArm, dirSign, p);
        }
    }

    private static void tickAudioCues(LocalPlayer player, float p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        if (!activePm4) {
            if (activeAction == BlastNetwork.DETONATOR_ANIM_FIRE) {
                if (!sfxStep1Fired && p >= 0.21F) {
                    sfxStep1Fired = true;
                    mc.level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(),
                            BlastSounds.DETONATOR_CLICK.get(), SoundSource.PLAYERS, 0.72F, 1.18F, false);
                }
                if (!sfxStep2Fired && p >= 0.39F) {
                    sfxStep2Fired = true;
                    mc.level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(),
                            BlastSounds.DETONATOR_CLICK.get(), SoundSource.PLAYERS, 0.92F, 0.94F, false);
                }
            }
        } else {
            if (activeAction == BlastNetwork.DETONATOR_ANIM_FIRE) {
                if (!sfxStep1Fired && p >= 0.16F) {
                    sfxStep1Fired = true;
                    mc.level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(),
                            BlastSounds.MINE_TRIGGER_CLICK.get(), SoundSource.PLAYERS, 0.60F, 1.32F, false);
                }
                if (!sfxStep2Fired && p >= 0.27F) {
                    sfxStep2Fired = true;
                    mc.level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(),
                            BlastSounds.MINE_TRIGGER_CLICK.get(), SoundSource.PLAYERS, 0.65F, 1.46F, false);
                }
                if (!sfxStep3Fired && p >= 0.40F) {
                    sfxStep3Fired = true;
                    mc.level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(),
                            BlastSounds.DETONATOR_CLICK.get(), SoundSource.PLAYERS, 0.98F, 0.78F, false);
                }
            }
        }
    }

    private static void renderM57FirstPerson(
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player,
            BedrockModel model,
            ResourceLocation texture,
            HumanoidArm holdArm,
            int dirSign,
            float p
    ) {
        float enter = smoothstep(0.00F, 0.14F, p);
        float exit = smoothstep(0.84F, 1.00F, p);
        float blend = enter * (1.0F - exit);

        float bailOpen = 0.0F;
        float leverSqueeze = 0.0F;
        float kickDown = 0.0F;
        float inspectTilt = 0.0F;
        float dryShake = 0.0F;

        switch (activeAction) {
            case BlastNetwork.DETONATOR_ANIM_FIRE -> {
                float openRamp = smoothstep(0.05F, 0.17F, p);
                float closeRamp = 1.0F - smoothstep(0.64F, 0.84F, p);
                bailOpen = openRamp * closeRamp;

                float squeeze1 = pulse(p, 0.16F, 0.22F, 0.30F) * 0.90F;
                float squeeze2 = pulse(p, 0.30F, 0.39F, 0.56F) * 1.00F;
                leverSqueeze = Math.max(squeeze1, squeeze2);
                kickDown = squeeze1 * 0.50F + squeeze2;
            }
            case BlastNetwork.DETONATOR_ANIM_EMPTY -> {
                leverSqueeze = pulse(p, 0.22F, 0.42F, 0.70F) * 0.72F;
                dryShake = Mth.sin(p * Mth.PI * 4.0F) * pulse(p, 0.25F, 0.50F, 0.85F);
                kickDown = leverSqueeze * 0.35F;
            }
            default -> inspectTilt = Mth.sin(p * Mth.PI);
        }

        PoseStack poseStack = event.getPoseStack();
        float mx = dirSign * (0.44F - 0.13F * blend) + 0.025F * dryShake;
        float my = -0.36F + 0.12F * blend - 0.045F * kickDown;
        float mz = -0.64F + 0.05F * blend - 0.015F * kickDown;

        // 1. 方案 B：利用精确前向运动学反解将拳头紧扣 M57 右下底座，手臂自然隐入底边之外
        renderArmWithFistAt(
                poseStack, event, playerRenderer, player, holdArm,
                mx + dirSign * 0.06F,
                my - 0.14F + 0.01F * blend,
                mz + 0.04F,
                -14.0F + 6.0F * kickDown,
                dirSign * (8.0F - 4.0F * leverSqueeze)
        );

        // 2. M57 捏发盒锚定在右下自然持握位微向视角内收：保险翻开 -> 双捏顿挫 -> 扣回
        poseStack.pushPose();
        poseStack.translate(mx, my, mz);
        poseStack.mulPose(Axis.XP.rotationDegrees(-8.0F + 7.0F * kickDown + 6.0F * inspectTilt));
        poseStack.mulPose(Axis.YP.rotationDegrees(dirSign * (150.0F - 14.0F * inspectTilt)));
        poseStack.mulPose(Axis.ZP.rotationDegrees(dirSign * (-8.0F - 9.0F * leverSqueeze + 6.0F * dryShake)));
        float scale = 0.92F;
        poseStack.scale(scale, scale, scale);
        poseStack.translate(0.0F, -3.4F / 16.0F, 0.0F);

        BedrockBone leverBone = model.getBone("clacker_lever");
        BedrockBone bailBone = model.getBone("safety_bail");
        Quaternionf leverOrigRot = leverBone != null ? new Quaternionf(leverBone.rotation) : null;
        Quaternionf bailOrigRot = bailBone != null ? new Quaternionf(bailBone.rotation) : null;

        try {
            if (bailBone != null && bailOrigRot != null && bailOpen > 0.001F) {
                // 正 Z 坐标系下（-X_mc = +X_bb），绕 Z 负角将跨杆向下外翻让开捏柄通道
                bailBone.rotation.set(bailOrigRot).rotateZ(-1.25F * bailOpen);
            }
            if (leverBone != null && leverOrigRot != null && leverSqueeze > 0.001F) {
                // 正 Z 旋转将高位外翘压柄向机身（-X_mc）用力压合
                leverBone.rotation.set(leverOrigRot).rotateZ(0.38F * leverSqueeze);
            }
            model.renderToBuffer(
                    poseStack,
                    event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(texture)),
                    event.getPackedLight(),
                    OverlayTexture.NO_OVERLAY
            );
        } finally {
            if (leverBone != null && leverOrigRot != null) {
                leverBone.rotation.set(leverOrigRot);
            }
            if (bailBone != null && bailOrigRot != null) {
                bailBone.rotation.set(bailOrigRot);
            }
        }
        poseStack.popPose();
    }

    private static void renderPm4FirstPerson(
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player,
            BedrockModel model,
            ResourceLocation texture,
            HumanoidArm holdArm,
            HumanoidArm offArm,
            int dirSign,
            float p
    ) {
        float enter = smoothstep(0.00F, 0.14F, p);
        float exit = smoothstep(0.84F, 1.00F, p);
        float blend = enter * (1.0F - exit);

        float crankSpinRad = 0.0F;
        float crankJitter = 0.0F;
        float plungerPress = 0.0F;
        float offArmBlend = 0.0F;
        float offCrankPhase = 0.0F;
        float offSlamPhase = 0.0F;
        float switchTilt = 0.0F;

        switch (activeAction) {
            case BlastNetwork.DETONATOR_ANIM_FIRE -> {
                float crankWindow = Mth.clamp((p - 0.14F) / 0.21F, 0.0F, 1.0F);
                crankSpinRad = crankWindow * Mth.PI * 4.0F;
                crankJitter = (p >= 0.14F && p <= 0.35F) ? Mth.sin(crankWindow * Mth.PI * 4.0F) : 0.0F;
                plungerPress = pulse(p, 0.35F, 0.42F, 0.72F);
                offArmBlend = smoothstep(0.05F, 0.15F, p) * (1.0F - smoothstep(0.68F, 0.90F, p));
                offCrankPhase = (p >= 0.14F && p <= 0.35F) ? Mth.sin(crankWindow * Mth.PI * 4.0F) : 0.0F;
                offSlamPhase = smoothstep(0.32F, 0.41F, p) * (1.0F - smoothstep(0.56F, 0.74F, p));
            }
            case BlastNetwork.DETONATOR_ANIM_EMPTY -> {
                float halfCrank = Mth.clamp((p - 0.14F) / 0.24F, 0.0F, 1.0F);
                crankSpinRad = halfCrank * Mth.PI * 1.4F;
                plungerPress = pulse(p, 0.34F, 0.48F, 0.74F) * 0.75F;
                offArmBlend = smoothstep(0.08F, 0.20F, p) * (1.0F - smoothstep(0.68F, 0.92F, p));
                offSlamPhase = plungerPress * 0.75F;
            }
            default -> switchTilt = Mth.sin(p * Mth.PI);
        }

        PoseStack poseStack = event.getPoseStack();

        // 1. PM-4 箱体置于中下偏外胸前近景持握位，主手拳头精确贴紧箱底右侧
        float px = dirSign * (0.34F - 0.16F * blend) + 0.012F * crankJitter;
        float py = -0.36F + 0.12F * blend - 0.06F * plungerPress;
        float pz = -0.64F + 0.06F * blend;

        renderArmWithFistAt(
                poseStack, event, playerRenderer, player, holdArm,
                px + dirSign * 0.10F,
                py - 0.13F,
                pz + 0.04F,
                -14.0F + 6.0F * plungerPress,
                dirSign * 8.0F
        );

        poseStack.pushPose();
        poseStack.translate(px, py, pz);
        poseStack.mulPose(Axis.XP.rotationDegrees(-12.0F + 9.0F * plungerPress + 8.0F * switchTilt));
        poseStack.mulPose(Axis.YP.rotationDegrees(dirSign * (148.0F - 14.0F * switchTilt)));
        poseStack.mulPose(Axis.ZP.rotationDegrees(dirSign * (-4.0F + 5.0F * crankJitter)));
        float scale = 0.90F;
        poseStack.scale(scale, scale, scale);
        poseStack.translate(0.0F, -2.9F / 16.0F, 0.0F);

        BedrockBone crankBone = model.getBone("pm4_crank");
        BedrockBone buttonBone = model.getBone("pm4_button");
        Quaternionf crankOrigRot = crankBone != null ? new Quaternionf(crankBone.rotation) : null;
        float buttonOrigY = buttonBone != null ? buttonBone.y : 0.0F;

        try {
            if (crankBone != null && crankOrigRot != null && Math.abs(crankSpinRad) > 0.001F) {
                crankBone.rotation.set(crankOrigRot).rotateX(crankSpinRad);
            }
            if (buttonBone != null && plungerPress > 0.001F) {
                buttonBone.y = buttonOrigY - 0.56F * plungerPress;
            }
            model.renderToBuffer(
                    poseStack,
                    event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(texture)),
                    event.getPackedLight(),
                    OverlayTexture.NO_OVERLAY
            );
        } finally {
            if (crankBone != null && crankOrigRot != null) {
                crankBone.rotation.set(crankOrigRot);
            }
            if (buttonBone != null) {
                buttonBone.y = buttonOrigY;
            }
        }
        poseStack.popPose();

        // 2. 副手（运动学精确反解对齐摇柄与顶部红色柱塞）：贴箱绕圈摇动发电机手柄 -> 略抬并垂直下拍柱塞
        if (offArmBlend > 0.02F) {
            float offDir = -dirSign;
            float slamLift = pulse(p, 0.30F, 0.36F, 0.44F);
            float moveOver = smoothstep(0.32F, 0.41F, p);
            float crankCos = (p >= 0.14F && p <= 0.35F) ? Mth.cos(crankSpinRad) : 0.0F;
            float crankSin = (p >= 0.14F && p <= 0.35F) ? Mth.sin(crankSpinRad) : 0.0F;

            float fistX = Mth.lerp(moveOver, px - dirSign * (0.13F - 0.03F * crankCos), px - dirSign * 0.04F)
                    + offDir * 0.24F * (1.0F - offArmBlend);
            float fistY = Mth.lerp(moveOver, py + 0.00F + 0.035F * crankSin, py + 0.14F - 0.07F * offSlamPhase)
                    + 0.10F * slamLift - 0.32F * (1.0F - offArmBlend);
            float fistZ = pz + 0.02F;

            float oxp = -18.0F + 8.0F * offSlamPhase;
            float ozp = offDir * (18.0F - 6.0F * offSlamPhase + 5.0F * offCrankPhase);

            renderArmWithFistAt(
                    poseStack, event, playerRenderer, player, offArm,
                    fistX, fistY, fistZ, oxp, ozp
            );
        }
    }

    /**
     * 前向运动学精确反解：令手臂 4×4 拳心前端（局部 (-armSign/16, +0.54, 0)）精准落在相机空间 (fistX, fistY, fistZ)，
     * 避免经验平移/旋转导致的穿模挡屏与偏位问题。
     */
    private static void renderArmWithFistAt(
            PoseStack poseStack,
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player,
            HumanoidArm arm,
            float fistX,
            float fistY,
            float fistZ,
            float xpDeg,
            float zpDeg
    ) {
        int armSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;
        float xpRad = (float) Math.toRadians(xpDeg);
        float zpRad = (float) Math.toRadians(zpDeg);

        float localCenterX = -armSign * (1.0F / 16.0F);
        float localTipY = 0.54F;
        float rotX = localCenterX * Mth.cos(zpRad) - localTipY * Mth.sin(zpRad);
        float rotY0 = localCenterX * Mth.sin(zpRad) + localTipY * Mth.cos(zpRad);
        float rotY = rotY0 * Mth.cos(xpRad);
        float rotZ = rotY0 * Mth.sin(xpRad);

        poseStack.pushPose();
        poseStack.translate(fistX - rotX, fistY - rotY, fistZ - rotZ);
        poseStack.mulPose(Axis.XP.rotationDegrees(xpDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(zpDeg));
        poseStack.translate(armSign * (5.0F / 16.0F), -2.0F / 16.0F, 0.0F);
        renderPlayerArm(poseStack, event, playerRenderer, player, arm);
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

    private static float pulse(float x, float start, float peak, float end) {
        if (x <= start || x >= end) {
            return 0.0F;
        }
        if (x <= peak) {
            return smoothstep(start, peak, x);
        }
        return 1.0F - smoothstep(peak, end, x);
    }
}
