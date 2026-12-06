package com.taczbastion.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.BastionConfig;
import com.taczbastion.client.model.ArmorModelPoseHelper;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.client.model.HelmetMountProfile;
import com.taczbastion.client.renderer.HelmetModuleRenderer;
import com.taczbastion.client.screen.HelmetScreen;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 第一人称手持头盔电影级检视与实景改件控制器：
 * - 入镜先平滑低头，再由真实皮肤单手将 3D 头盔托举至视野中央；
 * - 实时将头盔 8 个装配位投影到屏幕坐标并计算面向遮挡因子；
 * - 点击背面被遮挡的锚点时触发专用“腕翻亮面”弧线翻转动画，待目标转向正面前瞬出折线小面板；
 * - 点击“戴上”时播放向额头扣戴退镜动画；退镜或受击时自动平滑归位。
 */
public final class HelmetInspectController {
    private static final long ENTER_CAMERA_MS = 320L;
    private static final long HAND_LIFT_DELAY_MS = 100L;
    private static final long HAND_LIFT_MS = 430L;
    private static final long EXIT_LOWER_MS = 300L;
    private static final long EXIT_EQUIP_MS = 340L;
    private static final long FLIP_REVEAL_MS = 420L;
    private static final long FOCUS_SETTLE_MS = 220L;
    private static final long REFIT_IMPULSE_MS = 220L;
    private static final float HELMET_SCALE = 0.56F;

    public record ProjectedAnchor(
            int slotIndex,
            String label,
            float normU,
            float normV,
            float depthZ,
            float facingDot,
            boolean occluded,
            boolean equipped,
            float focusYaw,
            float focusPitch
    ) {
    }

    private static boolean active = false;
    private static boolean exiting = false;
    private static boolean equipExitMode = false;
    private static InteractionHand activeHand = InteractionHand.MAIN_HAND;
    private static ItemStack renderFallbackStack = ItemStack.EMPTY;
    @Nullable
    private static CameraType savedCameraType = null;

    private static long enterStartMs = 0L;
    private static long exitStartMs = 0L;
    private static float exitFromBlend = 1.0F;
    private static long lastFrameMs = 0L;

    private static float viewYaw = -22.0F;
    private static float viewPitch = -11.0F;

    private static boolean flipping = false;
    private static boolean flipIsTossArc = false;
    private static long flipStartMs = 0L;
    private static long flipDurationMs = FLIP_REVEAL_MS;
    private static float flipStartYaw = 0.0F;
    private static float flipStartPitch = 0.0F;
    private static float flipTargetYaw = 0.0F;
    private static float flipTargetPitch = 0.0F;
    private static float flipDirSign = 1.0F;
    private static boolean popupWaitingForFlip = false;
    private static int pendingRevealSlot = -1;

    private static float targetZoom = 0.0F;
    private static float smoothedZoom = 0.0F;
    private static float targetCursorNx = 0.0F;
    private static float targetCursorNy = 0.0F;
    private static float smoothCursorNx = 0.0F;
    private static float smoothCursorNy = 0.0F;

    private static long refitImpulseMs = 0L;
    private static boolean refitImpulseEquip = true;
    private static boolean previewDeployed = false;
    private static float lastKnownHealth = -1.0F;
    private static float currentRoll = 0.0F;

    private static final List<ProjectedAnchor> PROJECTED_ANCHORS = new ArrayList<>();
    private static long projectedFrameMs = 0L;
    private static int supportedSlotMask = 0;

    private HelmetInspectController() {
    }

    public static void openSession(
            InteractionHand hand,
            ItemStack initialHelmet,
            int supportedMask,
            boolean initialPreviewDeployed
    ) {
        if (!BastionConfig.isImmersiveHelmetInspect()) {
            return;
        }
        ArmorInspectController.reset();
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.getCameraType() != CameraType.FIRST_PERSON) {
            if (savedCameraType == null) {
                savedCameraType = mc.options.getCameraType();
            }
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        long now = Util.getMillis();
        active = true;
        exiting = false;
        equipExitMode = false;
        activeHand = hand != null ? hand : InteractionHand.MAIN_HAND;
        renderFallbackStack = initialHelmet != null && !initialHelmet.isEmpty() ? initialHelmet.copy() : ItemStack.EMPTY;
        supportedSlotMask = supportedMask;
        previewDeployed = initialPreviewDeployed;

        enterStartMs = now;
        lastFrameMs = now;
        viewYaw = -22.0F;
        viewPitch = -11.0F;
        flipping = false;
        flipIsTossArc = false;
        popupWaitingForFlip = false;
        pendingRevealSlot = -1;

        targetZoom = 0.0F;
        smoothedZoom = 0.0F;
        targetCursorNx = 0.0F;
        targetCursorNy = 0.0F;
        smoothCursorNx = 0.0F;
        smoothCursorNy = 0.0F;
        refitImpulseMs = 0L;
        currentRoll = 0.0F;
        PROJECTED_ANCHORS.clear();
        projectedFrameMs = 0L;
        lastKnownHealth = mc.player != null ? mc.player.getHealth() : -1.0F;
    }

    public static void beginExit() {
        if (!active || exiting) {
            return;
        }
        exitFromBlend = currentLookBlend();
        exiting = true;
        equipExitMode = false;
        exitStartMs = Util.getMillis();
        flipping = false;
        popupWaitingForFlip = false;
        pendingRevealSlot = -1;
        PROJECTED_ANCHORS.clear();
    }

    public static void beginEquipExit(ItemStack helmetSnapshot) {
        if (helmetSnapshot != null && !helmetSnapshot.isEmpty()) {
            renderFallbackStack = helmetSnapshot.copy();
        }
        if (!active) {
            return;
        }
        exitFromBlend = currentLookBlend();
        exiting = true;
        equipExitMode = true;
        exitStartMs = Util.getMillis();
        flipping = false;
        popupWaitingForFlip = false;
        pendingRevealSlot = -1;
        PROJECTED_ANCHORS.clear();
    }

    public static void reset() {
        restoreCameraTypeIfSaved();
        active = false;
        exiting = false;
        equipExitMode = false;
        renderFallbackStack = ItemStack.EMPTY;
        flipping = false;
        flipIsTossArc = false;
        popupWaitingForFlip = false;
        pendingRevealSlot = -1;
        targetZoom = 0.0F;
        smoothedZoom = 0.0F;
        targetCursorNx = 0.0F;
        targetCursorNy = 0.0F;
        smoothCursorNx = 0.0F;
        smoothCursorNy = 0.0F;
        refitImpulseMs = 0L;
        currentRoll = 0.0F;
        PROJECTED_ANCHORS.clear();
        projectedFrameMs = 0L;
        lastKnownHealth = -1.0F;
    }

    private static void restoreCameraTypeIfSaved() {
        if (savedCameraType != null) {
            Minecraft.getInstance().options.setCameraType(savedCameraType);
            savedCameraType = null;
        }
    }

    public static boolean isActive() {
        return active;
    }

    public static boolean isExiting() {
        return active && exiting;
    }

    public static boolean isEquipExiting() {
        return active && exiting && equipExitMode;
    }

    public static boolean isCameraControlling() {
        if (!active) {
            return false;
        }
        return currentLookBlend() > 0.001F || !exiting;
    }

    public static boolean isImmersiveScreenOpen() {
        if (!active || exiting) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc.screen instanceof HelmetScreen hs && hs.isImmersiveMode();
    }

    public static void setPreviewDeployed(boolean deployed) {
        previewDeployed = deployed;
    }

    public static void updateCursorNormalized(float nx, float ny) {
        targetCursorNx = Mth.clamp(nx, -1.0F, 1.0F);
        targetCursorNy = Mth.clamp(ny, -1.0F, 1.0F);
    }

    public static void adjustZoom(float delta) {
        if (!active || exiting) {
            return;
        }
        targetZoom = Mth.clamp(targetZoom + delta, -0.35F, 0.45F);
    }

    public static void applyManualDrag(float dragX, float dragY) {
        flipping = false;
        flipIsTossArc = false;
        popupWaitingForFlip = false;
        pendingRevealSlot = -1;
        viewYaw = Mth.wrapDegrees(viewYaw + dragX * 0.85F);
        viewPitch = Mth.clamp(viewPitch - dragY * 0.65F, -62.0F, 52.0F);
    }

    public static void focusAnchor(int slotIndex, float focusYaw, float focusPitch, boolean occluded) {
        long now = Util.getMillis();
        flipStartYaw = viewYaw;
        flipStartPitch = viewPitch;
        flipTargetYaw = focusYaw;
        flipTargetPitch = focusPitch > -5.0F ? -10.0F : Mth.clamp(focusPitch, -55.0F, 42.0F);

        float dy = Mth.wrapDegrees(flipTargetYaw - flipStartYaw);
        flipDirSign = dy >= 0.0F ? 1.0F : -1.0F;
        flipStartMs = now;
        flipping = true;

        if (occluded) {
            flipIsTossArc = true;
            flipDurationMs = FLIP_REVEAL_MS;
            popupWaitingForFlip = true;
            pendingRevealSlot = slotIndex;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && mc.player != null) {
                mc.level.playLocalSound(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ(),
                        SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.36F, 1.14F, false);
            }
        } else {
            flipIsTossArc = false;
            flipDurationMs = FOCUS_SETTLE_MS;
            popupWaitingForFlip = false;
            pendingRevealSlot = -1;
        }
    }

    public static boolean isWaitingForFlipReveal() {
        return popupWaitingForFlip;
    }

    public static int consumeFlipRevealReadySlot() {
        if (!popupWaitingForFlip || pendingRevealSlot < 0) {
            return -1;
        }
        long now = Util.getMillis();
        float p = flipDurationMs <= 0L ? 1.0F : Mth.clamp((now - flipStartMs) / (float) flipDurationMs, 0.0F, 1.0F);
        if (!flipping || p >= 0.58F) {
            int slot = pendingRevealSlot;
            popupWaitingForFlip = false;
            pendingRevealSlot = -1;
            return slot;
        }
        return -1;
    }

    public static void triggerRefitImpulse(boolean isEquip) {
        refitImpulseMs = Util.getMillis();
        refitImpulseEquip = isEquip;
    }

    public static float getLiftSettledAlpha() {
        if (!active || exiting) {
            return 0.0F;
        }
        long liftElapsed = Math.max(0L, Util.getMillis() - enterStartMs - HAND_LIFT_DELAY_MS);
        float raw = Mth.clamp((liftElapsed - 250.0F) / 180.0F, 0.0F, 1.0F);
        return easeOutCubic(raw);
    }

    public static List<ProjectedAnchor> getProjectedAnchors() {
        if (!active || exiting || projectedFrameMs <= 0L || (Util.getMillis() - projectedFrameMs) > 250L) {
            return List.of();
        }
        return List.copyOf(PROJECTED_ANCHORS);
    }

    public static void tickClient() {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (!exiting) {
            boolean screenValid = mc.screen instanceof HelmetScreen hs && hs.isImmersiveMode();
            boolean damaged = player == null || !player.isAlive() || player.hurtTime > 0
                    || (lastKnownHealth >= 0.0F && player.getHealth() < lastKnownHealth - 0.1F);
            if (damaged) {
                if (player != null) {
                    player.closeContainer();
                } else {
                    mc.setScreen(null);
                }
                beginExit();
                return;
            }
            if (!screenValid) {
                beginExit();
                return;
            }
            lastKnownHealth = player.getHealth();
        } else {
            long dur = equipExitMode ? EXIT_EQUIP_MS : EXIT_LOWER_MS;
            if (Util.getMillis() - exitStartMs >= dur) {
                boolean failedEquipScreen = equipExitMode
                        && mc.screen instanceof HelmetScreen hs
                        && hs.isImmersiveMode();
                reset();
                if (failedEquipScreen && player != null) {
                    player.closeContainer();
                }
            }
        }
    }

    public static double getFovDelta() {
        if (!active) {
            return 0.0D;
        }
        float blend = currentLookBlend();
        return -11.0D * blend - 6.0D * Math.max(0.0F, smoothedZoom) * blend;
    }

    public static void applyCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!isCameraControlling()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        HumanoidArm holdArm = player != null
                ? ((activeHand == InteractionHand.MAIN_HAND) ? player.getMainArm() : player.getMainArm().getOpposite())
                : HumanoidArm.RIGHT;
        int dirSign = (holdArm == HumanoidArm.RIGHT) ? 1 : -1;

        float lookBlend = currentLookBlend();
        float sec = (Util.getMillis() - enterStartMs) / 1000.0F;
        float swayPitch = Mth.sin(sec * 1.4F) * 0.22F * lookBlend;
        float swayYaw = Mth.cos(sec * 0.95F) * 0.26F * lookBlend;
        float cursorPitch = smoothCursorNy * 1.10F * lookBlend;
        float cursorYaw = smoothCursorNx * 1.60F * lookBlend;

        float basePitch = event.getPitch();
        float targetPitch = Mth.clamp(basePitch + 21.0F, 18.0F, 50.0F);
        currentRoll = -dirSign * 1.45F * lookBlend;

        event.setPitch(Mth.lerp(lookBlend, basePitch, targetPitch) + swayPitch + cursorPitch);
        event.setYaw(event.getYaw() + swayYaw + cursorYaw);
        event.setRoll(event.getRoll() + currentRoll);
    }

    public static void renderFirstPersonOverride(
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player
    ) {
        if (!isCameraControlling()) {
            return;
        }
        boolean renderOnMainInstead = event.getHand() == InteractionHand.MAIN_HAND
                && activeHand == InteractionHand.OFF_HAND
                && exiting
                && player.getOffhandItem().isEmpty();
        if (event.getHand() != activeHand && !renderOnMainInstead) {
            event.setCanceled(true);
            return;
        }
        event.setCanceled(true);

        Minecraft mc = Minecraft.getInstance();
        ItemStack liveStack = resolveLiveStack(mc, player);
        if (liveStack.isEmpty() || !(liveStack.getItem() instanceof TacticalHelmetItem helmetItem)) {
            return;
        }
        String modelKey = helmetItem.getModelKey();
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);

        long now = Util.getMillis();
        float dt = lastFrameMs > 0L ? Mth.clamp((now - lastFrameMs) / 1000.0F, 0.001F, 0.05F) : 0.016F;
        lastFrameMs = now;

        smoothedZoom += (targetZoom - smoothedZoom) * (1.0F - (float) Math.exp(-dt * 11.0D));
        float cursorAlpha = 1.0F - (float) Math.exp(-dt * 8.0D);
        smoothCursorNx += (targetCursorNx - smoothCursorNx) * cursorAlpha;
        smoothCursorNy += (targetCursorNy - smoothCursorNy) * cursorAlpha;

        float flipT = 0.0F;
        if (flipping) {
            flipT = flipDurationMs <= 0L ? 1.0F : Mth.clamp((now - flipStartMs) / (float) flipDurationMs, 0.0F, 1.0F);
            float eased = easeInOutCubic(flipT);
            viewYaw = Mth.wrapDegrees(flipStartYaw + Mth.wrapDegrees(flipTargetYaw - flipStartYaw) * eased);
            viewPitch = Mth.lerp(eased, flipStartPitch, flipTargetPitch);
            if (flipT >= 1.0F) {
                flipping = false;
                flipIsTossArc = false;
            }
        }

        float liftRaw = Mth.clamp((now - enterStartMs - HAND_LIFT_DELAY_MS) / (float) HAND_LIFT_MS, 0.0F, 1.0F);
        float lift = easeOutBackMild(liftRaw);

        float exitY = 0.0F;
        float exitZ = 0.0F;
        float exitPitchDeg = 0.0F;
        if (exiting) {
            long dur = equipExitMode ? EXIT_EQUIP_MS : EXIT_LOWER_MS;
            float exitRaw = Mth.clamp((now - exitStartMs) / (float) dur, 0.0F, 1.0F);
            if (equipExitMode) {
                float ep = easeInOutCubic(exitRaw);
                exitY = 0.44F * ep;
                exitZ = 0.34F * ep;
                exitPitchDeg = -28.0F * ep;
            } else {
                float ep = exitRaw * exitRaw * exitRaw;
                exitY = -0.58F * ep;
                exitZ = 0.14F * ep;
                exitPitchDeg = 24.0F * ep;
            }
        }

        float arc = (flipping && flipIsTossArc) ? Mth.sin(flipT * Mth.PI) : 0.0F;
        float flipLiftY = 0.048F * arc;
        float flipPullZ = 0.024F * arc;
        float flipRollDeg = flipDirSign * 14.0F * arc;

        float impY = 0.0F;
        float impPitch = 0.0F;
        if (refitImpulseMs > 0L) {
            long impAge = now - refitImpulseMs;
            if (impAge < REFIT_IMPULSE_MS) {
                float it = Mth.clamp(impAge / (float) REFIT_IMPULSE_MS, 0.0F, 1.0F);
                float imp = Mth.sin(it * Mth.PI) * (1.0F - it * 0.35F);
                impY = (refitImpulseEquip ? -0.024F : 0.016F) * imp;
                impPitch = (refitImpulseEquip ? 3.8F : -2.6F) * imp;
            } else {
                refitImpulseMs = 0L;
            }
        }

        float sec = (now - enterStartMs) / 1000.0F;
        float breathY = Mth.sin(sec * 1.55F) * 0.0055F;
        float breathX = Mth.cos(sec * 1.05F) * 0.0038F;

        HumanoidArm holdArm = (activeHand == InteractionHand.MAIN_HAND)
                ? player.getMainArm()
                : player.getMainArm().getOpposite();
        int dirSign = (holdArm == HumanoidArm.RIGHT) ? 1 : -1;

        float hx = breathX - smoothCursorNx * 0.014F + dirSign * 0.14F * (1.0F - lift);
        float hy = -0.02F + breathY - smoothCursorNy * 0.010F - 0.54F * (1.0F - lift) + flipLiftY + impY + exitY;
        float hz = -0.60F + smoothedZoom * 0.24F + 0.14F * (1.0F - lift) + flipPullZ + exitZ;

        int sky = LightTexture.sky(event.getPackedLight());
        int block = Math.max(LightTexture.block(event.getPackedLight()), 6);
        int inspectLight = LightTexture.pack(block, sky);

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource bufferSource = event.getMultiBufferSource();

        // 1. 单手托举玩家手臂：前向运动学将拳背紧贴头盔底部侧后沿，不穿模、不扭曲
        float yawFollow = Mth.clamp(Mth.sin(Mth.DEG_TO_RAD * (viewYaw + 22.0F)), -1.0F, 1.0F);
        float fistX = hx + dirSign * 0.138F + yawFollow * 0.014F;
        float fistY = hy - 0.175F - 0.018F * arc + impY * 0.7F;
        float fistZ = hz + 0.022F;
        float armXp = -22.0F - 9.0F * arc + 14.0F * (1.0F - lift) + exitPitchDeg * 0.45F;
        float armZp = dirSign * (14.0F + 10.0F * arc * flipDirSign);
        renderArmWithFistAt(poseStack, bufferSource, inspectLight, playerRenderer, player, holdArm,
                fistX, fistY, fistZ, armXp, armZp);

        // 2. 渲染手中实时头盔模型与已装配外挂（含折叠预览态）
        ItemStack renderHelmet = liveStack;
        if (hasFoldableModule(liveStack)) {
            renderHelmet = liveStack.copy();
            if (HelmetStorage.getEquippedNvgKey(renderHelmet) != null) {
                HelmetStorage.setNvgActive(renderHelmet, previewDeployed);
            }
            if (HelmetStorage.hasGoggles(renderHelmet)) {
                HelmetStorage.setGogglesDown(renderHelmet, previewDeployed);
            }
            if (HelmetStorage.hasVisor(renderHelmet)) {
                HelmetStorage.setVisorDown(renderHelmet, previewDeployed);
            }
        }
        ArmorModelPoseHelper.applyForStack(model, modelKey, renderHelmet);

        poseStack.pushPose();
        try {
            poseStack.translate(hx, hy, hz);
            poseStack.scale(HELMET_SCALE, HELMET_SCALE, HELMET_SCALE);
            poseStack.mulPose(Axis.ZP.rotationDegrees(flipRollDeg + dirSign * 18.0F * (1.0F - lift)));
            poseStack.mulPose(Axis.XP.rotationDegrees(-viewPitch + impPitch + 22.0F * (1.0F - lift) + exitPitchDeg));
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F + viewYaw));
            poseStack.translate(0.0F, -4.5F / 16.0F, 0.0F);

            if (!exiting) {
                captureProjectedAnchors(poseStack.last().pose(), liveStack, modelKey, now);
            }

            boolean translucent = isTranslucentModel(modelKey);
            model.renderToBuffer(
                    poseStack,
                    bufferSource.getBuffer(translucent
                            ? RenderType.entityTranslucent(texture)
                            : RenderType.entityCutoutNoCull(texture)),
                    inspectLight,
                    OverlayTexture.NO_OVERLAY
            );
            HelmetModuleRenderer.renderHelmetModules(
                    poseStack, bufferSource, inspectLight, OverlayTexture.NO_OVERLAY, renderHelmet
            );
        } finally {
            poseStack.popPose();
        }
    }

    private static void captureProjectedAnchors(Matrix4f poseMatrix, ItemStack helmet, String modelKey, long now) {
        Matrix4f proj = RenderSystem.getProjectionMatrix();
        if (Math.abs(proj.m33()) >= 0.001F) {
            return;
        }
        Matrix4f camModel = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poseMatrix);
        Matrix4f mvp = new Matrix4f(proj).mul(camModel);

        Vector4f centerCam = new Vector4f(0.0F, 4.5F / 16.0F, 0.0F, 1.0F).mul(camModel);
        Vector3f toCam = new Vector3f(-centerCam.x(), -centerCam.y(), -centerCam.z());
        if (toCam.lengthSquared() < 1.0E-5F) {
            toCam.set(0.0F, 0.0F, 1.0F);
        } else {
            toCam.normalize();
        }

        PROJECTED_ANCHORS.clear();
        HelmetMountProfile profile = HelmetMountProfile.get(modelKey);
        for (HelmetMountProfile.NodeAnchor anchor : profile.railNodes()) {
            if (supportsSlot(anchor.slotIndex())) {
                projectSingleAnchor(anchor, helmet, camModel, mvp, centerCam, toCam);
            }
        }
        if (supportsSlot(HelmetStorage.SLOT_VISOR) && profile.visorNode() != null) {
            projectSingleAnchor(profile.visorNode(), helmet, camModel, mvp, centerCam, toCam);
        }
        PROJECTED_ANCHORS.sort(Comparator.comparingDouble(ProjectedAnchor::depthZ));
        projectedFrameMs = now;
    }

    private static void projectSingleAnchor(
            HelmetMountProfile.NodeAnchor anchor,
            ItemStack helmet,
            Matrix4f camModel,
            Matrix4f mvp,
            Vector4f centerCam,
            Vector3f toCam
    ) {
        float lx = anchor.x() / 16.0F;
        float ly = anchor.y() / 16.0F;
        float lz = anchor.z() / 16.0F;

        Vector4f camPos = new Vector4f(lx, ly, lz, 1.0F).mul(camModel);
        Vector3f outward = new Vector3f(
                camPos.x() - centerCam.x(),
                camPos.y() - centerCam.y(),
                camPos.z() - centerCam.z()
        );
        float facingDot = 1.0F;
        if (outward.lengthSquared() > 1.0E-5F) {
            outward.normalize();
            facingDot = outward.dot(toCam);
        }
        boolean occluded = facingDot < 0.08F;

        Vector4f clip = new Vector4f(lx, ly, lz, 1.0F).mul(mvp);
        if (clip.w() <= 0.05F) {
            return;
        }
        float u = 0.5F + (clip.x() / clip.w()) * 0.5F;
        float v = 0.5F - (clip.y() / clip.w()) * 0.5F;
        if (u < -0.15F || u > 1.15F || v < -0.15F || v > 1.15F) {
            return;
        }

        PROJECTED_ANCHORS.add(new ProjectedAnchor(
                anchor.slotIndex(),
                anchor.label(),
                u,
                v,
                camPos.z(),
                facingDot,
                occluded,
                HelmetStorage.hasModule(helmet, anchor.slotIndex()),
                anchor.focusYaw(),
                anchor.focusPitch()
        ));
    }

    private static boolean supportsSlot(int slotIndex) {
        return slotIndex >= 0 && slotIndex < HelmetStorage.TOTAL_SLOTS && (supportedSlotMask & (1 << slotIndex)) != 0;
    }

    private static ItemStack resolveLiveStack(Minecraft mc, LocalPlayer player) {
        if (!exiting && mc.screen instanceof HelmetScreen hs) {
            ItemStack menuStack = hs.getMenu().getLiveHeldStack();
            if (!menuStack.isEmpty()) {
                renderFallbackStack = menuStack.copy();
                return menuStack;
            }
        }
        if (!exiting) {
            ItemStack handStack = player.getItemInHand(activeHand);
            if (!handStack.isEmpty() && handStack.getItem() instanceof TacticalHelmetItem) {
                renderFallbackStack = handStack.copy();
                return handStack;
            }
        }
        return renderFallbackStack;
    }

    private static boolean hasFoldableModule(ItemStack helmet) {
        return !helmet.isEmpty() && (HelmetStorage.getEquippedNvgKey(helmet) != null
                || HelmetStorage.hasGoggles(helmet)
                || HelmetStorage.hasVisor(helmet));
    }

    private static boolean isTranslucentModel(String modelKey) {
        return "helmet_zsh1_2m".equals(modelKey)
                || "helmet_wj03_riot".equals(modelKey)
                || "helmet_k6_3".equals(modelKey)
                || modelKey.startsWith("gasmask_");
    }

    private static float currentLookBlend() {
        if (!active) {
            return 0.0F;
        }
        long now = Util.getMillis();
        if (!exiting) {
            float p = Mth.clamp((now - enterStartMs) / (float) ENTER_CAMERA_MS, 0.0F, 1.0F);
            return easeOutCubic(p);
        }
        long dur = equipExitMode ? EXIT_EQUIP_MS : EXIT_LOWER_MS;
        float p = Mth.clamp((now - exitStartMs) / (float) dur, 0.0F, 1.0F);
        float eased = p * p * (3.0F - 2.0F * p);
        return exitFromBlend * (1.0F - eased);
    }

    private static void renderArmWithFistAt(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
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
        if (arm == HumanoidArm.RIGHT) {
            playerRenderer.renderRightHand(poseStack, bufferSource, packedLight, player);
        } else {
            playerRenderer.renderLeftHand(poseStack, bufferSource, packedLight, player);
        }
        poseStack.popPose();
    }

    private static float easeOutCubic(float p) {
        float inv = 1.0F - Mth.clamp(p, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv;
    }

    private static float easeInOutCubic(float p) {
        float x = Mth.clamp(p, 0.0F, 1.0F);
        return x < 0.5F ? 4.0F * x * x * x : 1.0F - (float) Math.pow(-2.0F * x + 2.0F, 3.0D) / 2.0F;
    }

    private static float easeOutBackMild(float p) {
        float x = Mth.clamp(p, 0.0F, 1.0F);
        float c1 = 1.15F;
        float c3 = c1 + 1.0F;
        float xm1 = x - 1.0F;
        return 1.0F + c3 * xm1 * xm1 * xm1 + c1 * xm1 * xm1;
    }
}
