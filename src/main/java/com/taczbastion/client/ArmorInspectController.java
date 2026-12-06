package com.taczbastion.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.BastionConfig;
import com.taczbastion.client.model.ArmorModelPoseHelper;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.client.renderer.FlagPatchRenderer;
import com.taczbastion.client.renderer.ModularModuleRenderer;
import com.taczbastion.client.screen.ChestRigScreen;
import com.taczbastion.client.screen.PlateCarrierScreen;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.ChestRigSpec;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.registry.ModSounds;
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
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 第一人称手持防弹衣/战术弹挂电影级检视与实景微抽屉改装控制器：
 * - 单手托举检视 + 背面锚点腕翻亮面弧线翻转；
 * - 防弹衣前/后插板支持偏仪式感的另一只手（副手真实皮肤手臂）拿取真实 3D 插板模型塞入 / 抽出动画，
 *   配合四段式插板音效与防弹衣前胸/后背鼓包动态同步顶起/平复；
 * - 点击[穿上]播放贴胸扣穿退镜动画，受击或关闭界面自动平滑归位。
 */
public final class ArmorInspectController {
    public enum Mode {
        PLATE_CARRIER,
        CHEST_RIG
    }

    // 防弹衣锚点 ID
    public static final int ANCHOR_FRONT_PLATE = 0;
    public static final int ANCHOR_BACK_PLATE = 1;
    public static final int ANCHOR_FLAG_PATCH = 2;
    public static final int ANCHOR_CARRIER_POUCHES = 3;
    public static final int ANCHOR_CARRIER_BACKPACK = 4;
    public static final int ANCHOR_SHOULDER_LEFT = 5;
    public static final int ANCHOR_SHOULDER_RIGHT = 6;
    public static final int ANCHOR_GROIN = 7;

    // 战术弹挂锚点 ID
    public static final int ANCHOR_RIG_MAG = 10;
    public static final int ANCHOR_RIG_UTILITY = 11;
    public static final int ANCHOR_RIG_PATCH = 12;

    private static final long ENTER_CAMERA_MS = 320L;
    private static final long HAND_LIFT_DELAY_MS = 95L;
    private static final long HAND_LIFT_MS = 440L;
    private static final long EXIT_LOWER_MS = 300L;
    private static final long EXIT_EQUIP_MS = 340L;
    private static final long FLIP_REVEAL_MS = 420L;
    private static final long FOCUS_SETTLE_MS = 220L;
    private static final long REFIT_IMPULSE_MS = 220L;
    private static final long PLATE_INSERT_MS = 1520L;
    private static final long PLATE_EXTRACT_MS = 1420L;

    private record PlateAnimPose(
            boolean visible,
            float cx,
            float cy,
            float cz,
            float tiltXDeg,
            float yawOffsetDeg,
            float rollZDeg,
            float plateScale,
            float carryOff
    ) {
    }

    public record ProjectedAnchor(
            int anchorId,
            String labelKey,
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
    private static Mode mode = Mode.PLATE_CARRIER;
    private static InteractionHand activeHand = InteractionHand.MAIN_HAND;
    private static ItemStack renderFallbackStack = ItemStack.EMPTY;
    @Nullable
    private static CameraType savedCameraType = null;

    private static long enterStartMs = 0L;
    private static long exitStartMs = 0L;
    private static float exitFromBlend = 1.0F;
    private static long lastFrameMs = 0L;

    private static float viewYaw = -20.0F;
    private static float viewPitch = -9.0F;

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
    private static int pendingRevealAnchor = -1;

    private static float targetZoom = 0.0F;
    private static float smoothedZoom = 0.0F;
    private static float targetCursorNx = 0.0F;
    private static float targetCursorNy = 0.0F;
    private static float smoothCursorNx = 0.0F;
    private static float smoothCursorNy = 0.0F;

    private static long refitImpulseMs = 0L;
    private static boolean refitImpulseEquip = true;

    // 偏仪式感：另一只手真实拿取 3D 插板塞入 / 抽出动画状态
    private static boolean plateAnimActive = false;
    private static String plateAnimModelKey = "";
    private static boolean plateAnimBack = false;
    private static boolean plateAnimInsert = true;
    private static long plateAnimStartMs = 0L;
    private static int plateAnimSoundStage = 0;

    private static float lastKnownHealth = -1.0F;
    private static float currentRoll = 0.0F;

    private static final List<ProjectedAnchor> PROJECTED_ANCHORS = new ArrayList<>();
    private static long projectedFrameMs = 0L;

    private ArmorInspectController() {
    }

    public static void openSession(Mode inspectMode, InteractionHand hand, ItemStack initialStack) {
        if (!BastionConfig.isImmersiveArmorInspect()) {
            return;
        }
        HelmetInspectController.reset();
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
        mode = inspectMode != null ? inspectMode : Mode.PLATE_CARRIER;
        activeHand = hand != null ? hand : InteractionHand.MAIN_HAND;
        renderFallbackStack = initialStack != null && !initialStack.isEmpty() ? initialStack.copy() : ItemStack.EMPTY;

        enterStartMs = now;
        lastFrameMs = now;
        viewYaw = -20.0F;
        viewPitch = -9.0F;
        flipping = false;
        flipIsTossArc = false;
        popupWaitingForFlip = false;
        pendingRevealAnchor = -1;

        targetZoom = 0.0F;
        smoothedZoom = 0.0F;
        targetCursorNx = 0.0F;
        targetCursorNy = 0.0F;
        smoothCursorNx = 0.0F;
        smoothCursorNy = 0.0F;
        refitImpulseMs = 0L;
        plateAnimActive = false;
        plateAnimModelKey = "";
        plateAnimSoundStage = 0;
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
        pendingRevealAnchor = -1;
        plateAnimActive = false;
        PROJECTED_ANCHORS.clear();
    }

    public static void beginEquipExit(ItemStack snapshot) {
        if (snapshot != null && !snapshot.isEmpty()) {
            renderFallbackStack = snapshot.copy();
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
        pendingRevealAnchor = -1;
        plateAnimActive = false;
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
        pendingRevealAnchor = -1;
        targetZoom = 0.0F;
        smoothedZoom = 0.0F;
        targetCursorNx = 0.0F;
        targetCursorNy = 0.0F;
        smoothCursorNx = 0.0F;
        smoothCursorNy = 0.0F;
        refitImpulseMs = 0L;
        plateAnimActive = false;
        plateAnimModelKey = "";
        plateAnimSoundStage = 0;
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
        if (mode == Mode.PLATE_CARRIER) {
            return mc.screen instanceof PlateCarrierScreen pcs && pcs.isImmersiveMode();
        }
        return mc.screen instanceof ChestRigScreen crs && crs.isImmersiveMode();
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
        pendingRevealAnchor = -1;
        viewYaw = Mth.wrapDegrees(viewYaw + dragX * 0.85F);
        viewPitch = Mth.clamp(viewPitch - dragY * 0.65F, -60.0F, 50.0F);
    }

    public static void focusAnchor(int anchorId, float focusYaw, float focusPitch, boolean occluded) {
        long now = Util.getMillis();
        flipStartYaw = viewYaw;
        flipStartPitch = viewPitch;
        flipTargetYaw = focusYaw;
        flipTargetPitch = focusPitch > -5.0F
                ? -Mth.clamp(Math.max(8.0F, focusPitch), 8.0F, 16.0F)
                : Mth.clamp(focusPitch, -55.0F, 42.0F);

        float dy = Mth.wrapDegrees(flipTargetYaw - flipStartYaw);
        flipDirSign = dy >= 0.0F ? 1.0F : -1.0F;
        flipStartMs = now;
        flipping = true;

        if (occluded) {
            flipIsTossArc = true;
            flipDurationMs = FLIP_REVEAL_MS;
            popupWaitingForFlip = true;
            pendingRevealAnchor = anchorId;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && mc.player != null) {
                mc.level.playLocalSound(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ(),
                        SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.36F, 1.12F, false);
            }
        } else {
            flipIsTossArc = false;
            flipDurationMs = FOCUS_SETTLE_MS;
            popupWaitingForFlip = false;
            pendingRevealAnchor = -1;
        }
    }

    public static boolean isWaitingForFlipReveal() {
        return popupWaitingForFlip;
    }

    public static int consumeFlipRevealReadyAnchor() {
        if (!popupWaitingForFlip || pendingRevealAnchor < 0) {
            return -1;
        }
        long now = Util.getMillis();
        float p = flipDurationMs <= 0L ? 1.0F : Mth.clamp((now - flipStartMs) / (float) flipDurationMs, 0.0F, 1.0F);
        if (!flipping || p >= 0.58F) {
            int anchor = pendingRevealAnchor;
            popupWaitingForFlip = false;
            pendingRevealAnchor = -1;
            return anchor;
        }
        return -1;
    }

    public static void triggerRefitImpulse(boolean isEquip) {
        refitImpulseMs = Util.getMillis();
        refitImpulseEquip = isEquip;
    }

    /**
     * 触发偏仪式感的另一只手 3D 插板塞入 / 抽出动画。
     */
    public static void triggerPlateAnimation(ItemStack plateStack, boolean isBackPlate, boolean isInsert) {
        if (!active || exiting || plateStack == null || plateStack.isEmpty()) {
            triggerRefitImpulse(isInsert);
            return;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(plateStack.getItem());
        if (id == null) {
            triggerRefitImpulse(isInsert);
            return;
        }
        plateAnimModelKey = id.getPath();
        plateAnimBack = isBackPlate;
        plateAnimInsert = isInsert;
        plateAnimStartMs = Util.getMillis();
        plateAnimSoundStage = 0;
        plateAnimActive = true;
        if (!isBackPlate && Math.abs(Mth.wrapDegrees(viewYaw)) > 55.0F) {
            focusAnchor(ANCHOR_FRONT_PLATE, -20.0F, 10.0F, false);
        } else if (isBackPlate && Math.abs(Mth.wrapDegrees(viewYaw - 180.0F)) > 55.0F) {
            focusAnchor(ANCHOR_BACK_PLATE, 162.0F, 10.0F, false);
        }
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
            boolean screenValid = mode == Mode.PLATE_CARRIER
                    ? (mc.screen instanceof PlateCarrierScreen pcs && pcs.isImmersiveMode())
                    : (mc.screen instanceof ChestRigScreen crs && crs.isImmersiveMode());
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
                        && ((mc.screen instanceof PlateCarrierScreen pcs && pcs.isImmersiveMode())
                                || (mc.screen instanceof ChestRigScreen crs && crs.isImmersiveMode()));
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
        float swayPitch = Mth.sin(sec * 1.35F) * 0.22F * lookBlend;
        float swayYaw = Mth.cos(sec * 0.90F) * 0.26F * lookBlend;
        float cursorPitch = smoothCursorNy * 1.10F * lookBlend;
        float cursorYaw = smoothCursorNx * 1.60F * lookBlend;

        float basePitch = event.getPitch();
        float targetPitch = Mth.clamp(basePitch + 20.0F, 16.0F, 48.0F);
        currentRoll = -dirSign * 1.35F * lookBlend;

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
        if (liveStack.isEmpty()) {
            return;
        }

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

        float exitX = 0.0F;
        float exitY = 0.0F;
        float exitZ = 0.0F;
        float exitPitchDeg = 0.0F;
        if (exiting) {
            long dur = equipExitMode ? EXIT_EQUIP_MS : EXIT_LOWER_MS;
            float exitRaw = Mth.clamp((now - exitStartMs) / (float) dur, 0.0F, 1.0F);
            if (equipExitMode) {
                // 穿上：防弹衣/弹挂收拢贴合玩家胸腔并自然退镜
                float ep = easeInOutCubic(exitRaw);
                exitY = -0.24F * ep;
                exitZ = 0.42F * ep;
                exitPitchDeg = 20.0F * ep;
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
                impY = (refitImpulseEquip ? -0.022F : 0.015F) * imp;
                impPitch = (refitImpulseEquip ? 3.4F : -2.4F) * imp;
            } else {
                refitImpulseMs = 0L;
            }
        }

        // 插板仪式动作的节奏与反冲：推进/拍实瞬间给予防弹衣真实物理下沉与前倾
        float plateT = 0.0F;
        float platePatY = 0.0F;
        float platePatPitch = 0.0F;
        if (plateAnimActive) {
            long plateDur = plateAnimInsert ? PLATE_INSERT_MS : PLATE_EXTRACT_MS;
            long age = now - plateAnimStartMs;
            if (age >= plateDur) {
                plateAnimActive = false;
            } else {
                plateT = Mth.clamp(age / (float) plateDur, 0.0F, 1.0F);
                triggerPlateSoundStages(mc, player, plateAnimInsert, plateT);
                if (plateAnimInsert) {
                    float slide = smoothstep(0.37F, 0.66F, plateT);
                    float pat = Mth.sin(Mth.clamp((plateT - 0.74F) / 0.13F, 0.0F, 1.0F) * Mth.PI);
                    platePatY = -0.012F * Mth.sin(slide * Mth.PI) - 0.032F * pat;
                    platePatPitch = (plateAnimBack ? -4.8F : 5.2F) * pat;
                } else {
                    float pull = Mth.sin(Mth.clamp((plateT - 0.23F) / 0.39F, 0.0F, 1.0F) * Mth.PI);
                    platePatY = 0.016F * pull;
                    platePatPitch = -2.4F * pull;
                }
            }
        }

        float sec = (now - enterStartMs) / 1000.0F;
        float breathY = Mth.sin(sec * 1.50F) * 0.0050F;
        float breathX = Mth.cos(sec * 1.00F) * 0.0034F;

        HumanoidArm holdArm = (activeHand == InteractionHand.MAIN_HAND)
                ? player.getMainArm()
                : player.getMainArm().getOpposite();
        int dirSign = (holdArm == HumanoidArm.RIGHT) ? 1 : -1;

        float hx = breathX - smoothCursorNx * 0.014F + dirSign * 0.14F * (1.0F - lift) + exitX;
        float hy = -0.055F + breathY - smoothCursorNy * 0.010F - 0.54F * (1.0F - lift)
                + flipLiftY + impY + platePatY + exitY;
        float hz = -0.70F + smoothedZoom * 0.26F + 0.16F * (1.0F - lift) + flipPullZ + exitZ;

        int sky = LightTexture.sky(event.getPackedLight());
        int block = Math.max(LightTexture.block(event.getPackedLight()), 6);
        int inspectLight = LightTexture.pack(block, sky);

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource bufferSource = event.getMultiBufferSource();

        // 1. 单手托举手臂（贴住放大后护具外下侧边，比例收敛至 0.80F，不穿透前方弹匣袋与臀包）
        float yawFollow = Mth.clamp(Mth.sin(Mth.DEG_TO_RAD * (viewYaw + 20.0F)), -1.0F, 1.0F);
        float fistX = hx + dirSign * 0.285F + yawFollow * 0.016F;
        float fistY = hy - 0.250F - 0.016F * arc + (impY + platePatY) * 0.7F;
        float fistZ = hz + 0.048F;
        float armXp = -18.0F - 8.0F * arc + 14.0F * (1.0F - lift) + exitPitchDeg * 0.35F;
        float armZp = dirSign * (18.0F + 9.0F * arc * flipDirSign);
        renderArmWithFistAt(poseStack, bufferSource, inspectLight, playerRenderer, player, holdArm,
                fistX, fistY, fistZ, armXp, armZp, 0.80F, 0.96F);

        // 2. 渲染手中实时防弹衣或战术弹挂模型（以及同步的副手 3D 插板动画）
        if (liveStack.getItem() instanceof PlateCarrierItem pc) {
            renderHeldCarrierAndPlateAnim(
                    poseStack, bufferSource, inspectLight, playerRenderer, player, holdArm, pc, liveStack,
                    hx, hy, hz, lift, flipRollDeg, impPitch + platePatPitch, exitPitchDeg, plateT, now
            );
        } else if (liveStack.getItem() instanceof ChestRigItem rig) {
            renderHeldChestRig(
                    poseStack, bufferSource, inspectLight, rig, liveStack,
                    hx, hy, hz, lift, flipRollDeg, impPitch, exitPitchDeg, now
            );
        }
    }

    private static void renderHeldCarrierAndPlateAnim(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int inspectLight,
            PlayerRenderer playerRenderer,
            LocalPlayer player,
            HumanoidArm holdArm,
            PlateCarrierItem pc,
            ItemStack carrier,
            float hx,
            float hy,
            float hz,
            float lift,
            float flipRollDeg,
            float totalPitchImpulse,
            float exitPitchDeg,
            float plateT,
            long now
    ) {
        String modelKey = pc.getModelKey();
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);

        boolean realFront = pc.supportsPlates() && PlateCarrierStorage.hasPlate(carrier, PlateCarrierStorage.SLOT_FRONT);
        boolean realBack = pc.supportsPlates() && PlateCarrierStorage.hasPlate(carrier, PlateCarrierStorage.SLOT_BACK);
        boolean visualFront = realFront;
        boolean visualBack = realBack;
        if (plateAnimActive) {
            if (!plateAnimBack) {
                visualFront = plateAnimInsert ? (plateT >= 0.63F) : (plateT < 0.38F);
            } else {
                visualBack = plateAnimInsert ? (plateT >= 0.63F) : (plateT < 0.38F);
            }
        }

        int frontScars = PlateCarrierStorage.getCarrierSideScarsMask(carrier, PlateCarrierStorage.SLOT_FRONT);
        int backScars = PlateCarrierStorage.getCarrierSideScarsMask(carrier, PlateCarrierStorage.SLOT_BACK);
        int pouchMask = PlateCarrierStorage.getCarrierPouchFillMask(carrier);
        boolean hasLeftSh = pc.supportsModules() && PlateCarrierStorage.hasLeftShoulderModule(carrier);
        boolean hasRightSh = pc.supportsModules() && PlateCarrierStorage.hasRightShoulderModule(carrier);
        boolean hasGroin = pc.supportsModules() && PlateCarrierStorage.hasGroinModule(carrier);
        float backpackFillRatio = pc.getBackpackSlots() > 0
                ? Mth.clamp((float) PlateCarrierStorage.getCarrierBackpackFilledCount(carrier) / pc.getBackpackSlots(), 0.0F, 1.0F)
                : 0.0F;
        ArmorModelPoseHelper.applyCarrierState(
                model, modelKey, visualFront, visualBack, frontScars, backScars, pouchMask,
                hasLeftSh, hasRightSh, hasGroin, backpackFillRatio
        );

        boolean isHeavy = pc.supportsModules()
                || "body_armor_6b45".equals(modelKey) || "iotv_gen4".equals(modelKey) || "iba_otv".equals(modelKey);
        float modelScale = isHeavy ? 0.74F : 0.78F;
        int dirSign = (holdArm == HumanoidArm.RIGHT) ? 1 : -1;

        Matrix4f vestToCam = null;
        Matrix4f plateCenterToCam = null;
        poseStack.pushPose();
        try {
            poseStack.translate(hx, hy, hz);
            poseStack.scale(modelScale, modelScale, modelScale);
            poseStack.mulPose(Axis.ZP.rotationDegrees(flipRollDeg + dirSign * 16.0F * (1.0F - lift)));
            poseStack.mulPose(Axis.XP.rotationDegrees(-viewPitch + totalPitchImpulse + 20.0F * (1.0F - lift) + exitPitchDeg));
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F + viewYaw));
            poseStack.translate(0.0F, -6.0F / 16.0F, 0.0F);

            vestToCam = new Matrix4f(poseStack.last().pose());

            if (!exiting) {
                captureCarrierAnchors(poseStack.last().pose(), pc, carrier, modelKey, visualFront, visualBack, now);
            }

            model.renderToBuffer(
                    poseStack,
                    bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture)),
                    inspectLight,
                    OverlayTexture.NO_OVERLAY
            );
            FlagPatchRenderer.renderChestFlagPatch(
                    poseStack, bufferSource, inspectLight, OverlayTexture.NO_OVERLAY,
                    modelKey, carrier, visualFront
            );
            ModularModuleRenderer.renderCarrierModules(
                    poseStack, bufferSource, inspectLight, OverlayTexture.NO_OVERLAY,
                    carrier, null
            );
        } finally {
            poseStack.popPose();
        }

        // 在摄像机空间渲染 3D 插板（屏幕底外进出场弧线 + 袋口轴向对齐），并使副手拳头与插板边沿 100% 焊死同步
        if (plateAnimActive && !exiting && !plateAnimModelKey.isEmpty() && vestToCam != null) {
            plateCenterToCam = renderPlateInCameraSpace(
                    poseStack, bufferSource, inspectLight, holdArm, vestToCam, modelScale,
                    lift, flipRollDeg, totalPitchImpulse, exitPitchDeg, plateT
            );
        }
        if (plateAnimActive && !exiting && vestToCam != null && plateCenterToCam != null) {
            renderOffHandPlateArm(poseStack, bufferSource, inspectLight, playerRenderer, player,
                    holdArm.getOpposite(), vestToCam, plateCenterToCam, plateT);
        }
    }

    private static void renderHeldChestRig(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int inspectLight,
            ChestRigItem rigItem,
            ItemStack rig,
            float hx,
            float hy,
            float hz,
            float lift,
            float flipRollDeg,
            float impPitch,
            float exitPitchDeg,
            long now
    ) {
        String modelKey = rigItem.getModelKey();
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);
        ArmorModelPoseHelper.applyForStack(model, modelKey, rig);

        Minecraft mc = Minecraft.getInstance();
        HumanoidArm holdArm = mc.player != null
                ? ((activeHand == InteractionHand.MAIN_HAND) ? mc.player.getMainArm() : mc.player.getMainArm().getOpposite())
                : HumanoidArm.RIGHT;
        int dirSign = (holdArm == HumanoidArm.RIGHT) ? 1 : -1;
        float rigScale = 0.74F;

        poseStack.pushPose();
        try {
            poseStack.translate(hx, hy, hz);
            poseStack.scale(rigScale, rigScale, rigScale);
            poseStack.mulPose(Axis.ZP.rotationDegrees(flipRollDeg + dirSign * 16.0F * (1.0F - lift)));
            poseStack.mulPose(Axis.XP.rotationDegrees(-viewPitch + impPitch + 20.0F * (1.0F - lift) + exitPitchDeg));
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F + viewYaw));
            poseStack.translate(0.0F, -6.2F / 16.0F, 0.0F);

            if (!exiting) {
                captureChestRigAnchors(poseStack.last().pose(), rigItem.getSpec(), rig, now);
            }

            model.renderToBuffer(
                    poseStack,
                    bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture)),
                    inspectLight,
                    OverlayTexture.NO_OVERLAY
            );
            FlagPatchRenderer.renderChestRigFlagPatch(
                    poseStack, bufferSource, inspectLight, OverlayTexture.NO_OVERLAY, modelKey, rig
            );
        } finally {
            poseStack.popPose();
        }
    }

    private static float resolveOffLocalSign(HumanoidArm holdArm) {
        HumanoidArm offArm = holdArm.getOpposite();
        float offCamSign = (offArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        float cosRot = Mth.cos((180.0F + viewYaw) * Mth.DEG_TO_RAD);
        return (cosRot * offCamSign >= 0.0F) ? 1.0F : -1.0F;
    }

    private static PlateAnimPose computePlateAnimPose(HumanoidArm holdArm, float t) {
        float zFaceSign = plateAnimBack ? 1.0F : -1.0F;
        float offLocalSign = resolveOffLocalSign(holdArm);

        if (plateAnimInsert) {
            boolean visible = t < 0.66F;
            float carryOff = 1.0F - smoothstep(0.00F, 0.28F, t);
            float alignDrop = smoothstep(0.28F, 0.37F, t);
            float s = smoothstep(0.37F, 0.66F, t);
            float slideCurve = 0.72F * s + 0.28F * s * s;

            // 摄像机空间底侧外托举进场（carryOff: 1 -> 0），对准袋口（cy=12.0）微沉后顺滑塞入胸/背袋（cy=5.8）
            float cx = 0.0F;
            float cy = 12.0F - 0.6F * alignDrop - 5.6F * slideCurve;
            float cz = zFaceSign * (3.30F - 1.85F * slideCurve);
            float tiltXDeg = -zFaceSign * (16.0F * carryOff);
            float yawOffsetDeg = -offLocalSign * (24.0F * carryOff);
            float rollZDeg = offLocalSign * (18.0F * carryOff);
            return new PlateAnimPose(visible, cx, cy, cz, tiltXDeg, yawOffsetDeg, rollZDeg, 0.84F, carryOff);
        }

        boolean visible = t >= 0.23F;
        float p = smoothstep(0.23F, 0.62F, t);
        float pullCurve = 0.65F * p + 0.35F * (float) Math.sqrt(Math.max(0.0F, p));
        float carryOff = smoothstep(0.69F, 0.97F, t);

        // 从袋口抽出后沿摄像机侧下方弧线完全带出屏幕底边（t=0.97 彻底离场，留足缓冲再结束动画）
        float cx = 0.0F;
        float cy = 5.8F + 6.2F * pullCurve;
        float cz = zFaceSign * (1.45F + 1.85F * pullCurve);
        float tiltXDeg = -zFaceSign * (16.0F * carryOff);
        float yawOffsetDeg = -offLocalSign * (24.0F * carryOff);
        float rollZDeg = offLocalSign * (18.0F * carryOff);
        return new PlateAnimPose(visible, cx, cy, cz, tiltXDeg, yawOffsetDeg, rollZDeg, 0.84F, carryOff);
    }

    @Nullable
    private static Matrix4f renderPlateInCameraSpace(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            HumanoidArm holdArm,
            Matrix4f vestToCam,
            float modelScale,
            float lift,
            float flipRollDeg,
            float totalPitchImpulse,
            float exitPitchDeg,
            float t
    ) {
        BedrockModel plateModel = BedrockModelManager.INSTANCE.getSharedModel(plateAnimModelKey);
        PlateAnimPose pose = computePlateAnimPose(holdArm, t);
        ResourceLocation plateTex = BedrockModelManager.INSTANCE.getTexture(plateAnimModelKey);

        Vector4f alignedCam = new Vector4f(pose.cx() / 16.0F, pose.cy() / 16.0F, pose.cz() / 16.0F, 1.0F)
                .mul(vestToCam);
        HumanoidArm offArm = holdArm.getOpposite();
        float offCamSign = (offArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        float carryOff = pose.carryOff();
        float arcSin = Mth.sin(carryOff * Mth.PI);
        float stowX = offCamSign * 0.52F;
        float stowY = -0.86F;
        float stowZ = -0.42F;
        float px = Mth.lerp(carryOff, alignedCam.x(), stowX) + offCamSign * 0.075F * arcSin;
        float py = Mth.lerp(carryOff, alignedCam.y(), stowY) + 0.045F * arcSin;
        float pz = Mth.lerp(carryOff, alignedCam.z(), stowZ) + 0.050F * arcSin;

        int dirSign = (holdArm == HumanoidArm.RIGHT) ? 1 : -1;
        poseStack.pushPose();
        try {
            poseStack.translate(px, py, pz);
            poseStack.scale(modelScale, modelScale, modelScale);
            poseStack.mulPose(Axis.ZP.rotationDegrees(flipRollDeg + dirSign * 16.0F * (1.0F - lift)));
            poseStack.mulPose(Axis.XP.rotationDegrees(-viewPitch + totalPitchImpulse + 20.0F * (1.0F - lift) + exitPitchDeg));
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F + viewYaw));
            poseStack.mulPose(Axis.YP.rotationDegrees((plateAnimBack ? 180.0F : 0.0F) + pose.yawOffsetDeg()));
            poseStack.mulPose(Axis.XP.rotationDegrees(pose.tiltXDeg()));
            poseStack.mulPose(Axis.ZP.rotationDegrees(pose.rollZDeg()));
            poseStack.scale(pose.plateScale(), pose.plateScale(), pose.plateScale());

            Matrix4f plateCenterToCam = new Matrix4f(poseStack.last().pose());
            if (pose.visible() && plateModel != null) {
                poseStack.translate(0.0F, -6.15F / 16.0F, 0.0F);
                plateModel.renderToBuffer(
                        poseStack,
                        bufferSource.getBuffer(RenderType.entityCutoutNoCull(plateTex)),
                        packedLight,
                        OverlayTexture.NO_OVERLAY
                );
            }
            return plateCenterToCam;
        } finally {
            poseStack.popPose();
        }
    }

    private static void renderOffHandPlateArm(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            PlayerRenderer playerRenderer,
            LocalPlayer player,
            HumanoidArm offArm,
            Matrix4f vestToCam,
            Matrix4f plateCenterToCam,
            float t
    ) {
        float zFaceSign = plateAnimBack ? 1.0F : -1.0F;
        float offCamSign = (offArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        HumanoidArm holdArm = offArm.getOpposite();
        float offLocalSign = resolveOffLocalSign(holdArm);

        // 直接从插板局部几何中心变换得到摄像机空间手握点（前/后板 YP(180) 对称对齐，适当压低握点避免抬手过高）
        float plateGripLocalX = (plateAnimBack ? -offLocalSign : offLocalSign) * 3.6F;
        Vector4f camGrip = new Vector4f(plateGripLocalX / 16.0F, 1.2F / 16.0F, -0.55F / 16.0F, 1.0F)
                .mul(plateCenterToCam);

        float camX;
        float camY;
        float camZ;
        float restX = offCamSign * 0.56F;
        float restY = -0.86F;
        float restZ = -0.38F;

        if (plateAnimInsert) {
            float patPulse = Mth.sin(Mth.clamp((t - 0.74F) / 0.13F, 0.0F, 1.0F) * Mth.PI);
            Vector4f camPat = new Vector4f(
                    0.0F,
                    7.0F / 16.0F,
                    (zFaceSign * (4.3F - 1.35F * patPulse)) / 16.0F,
                    1.0F
            ).mul(vestToCam);

            float toPocket = smoothstep(0.66F, 0.74F, t);
            float leaveBlend = 1.0F - smoothstep(0.86F, 0.97F, t);

            float holdX = Mth.lerp(toPocket, camGrip.x(), camPat.x());
            float holdY = Mth.lerp(toPocket, camGrip.y(), camPat.y());
            float holdZ = Mth.lerp(toPocket, camGrip.z(), camPat.z());

            camX = Mth.lerp(leaveBlend, restX, holdX);
            camY = Mth.lerp(leaveBlend, restY, holdY);
            camZ = Mth.lerp(leaveBlend, restZ, holdZ);
        } else {
            Vector4f camReach = new Vector4f(
                    (offLocalSign * 2.8F) / 16.0F,
                    9.2F / 16.0F,
                    (zFaceSign * 3.5F) / 16.0F,
                    1.0F
            ).mul(vestToCam);

            float enterBlend = smoothstep(0.00F, 0.22F, t);
            float grab = smoothstep(0.18F, 0.25F, t);

            float reachX = Mth.lerp(grab, camReach.x(), camGrip.x());
            float reachY = Mth.lerp(grab, camReach.y(), camGrip.y());
            float reachZ = Mth.lerp(grab, camReach.z(), camGrip.z());

            camX = Mth.lerp(enterBlend, restX, reachX);
            camY = Mth.lerp(enterBlend, restY, reachY);
            camZ = Mth.lerp(enterBlend, restZ, reachZ);
        }

        // 从玩家镜头后下方的真实肩部锚点连向手握目标，消除任何高度/FOV 下的手臂平口悬空感
        float shoulderX = offCamSign * 0.44F;
        float shoulderY = -0.46F;
        float shoulderZ = 0.06F;
        renderArmFromShoulderToFist(poseStack, bufferSource, packedLight, playerRenderer, player, offArm,
                camX, camY, camZ, shoulderX, shoulderY, shoulderZ, 0.78F, 0.95F);
    }

    private static void triggerPlateSoundStages(Minecraft mc, LocalPlayer player, boolean insert, float t) {
        if (mc.level == null) {
            return;
        }
        double x = player.getX();
        double y = player.getEyeY();
        double z = player.getZ();
        if (insert) {
            if ((plateAnimSoundStage & 1) == 0 && t >= 0.13F) {
                plateAnimSoundStage |= 1;
                mc.level.playLocalSound(x, y, z, ModSounds.PLATE_VELCRO_RIP.get(), SoundSource.PLAYERS, 0.70F, 1.00F, false);
            }
            if ((plateAnimSoundStage & 2) == 0 && t >= 0.37F) {
                plateAnimSoundStage |= 2;
                mc.level.playLocalSound(x, y, z, ModSounds.PLATE_SLIDE_IN.get(), SoundSource.PLAYERS, 0.74F, 0.94F, false);
            }
            if ((plateAnimSoundStage & 4) == 0 && t >= 0.63F) {
                plateAnimSoundStage |= 4;
                mc.level.playLocalSound(x, y, z, ModSounds.PLATE_SEAT_THUD.get(), SoundSource.PLAYERS, 0.72F, 0.98F, false);
            }
            if ((plateAnimSoundStage & 8) == 0 && t >= 0.77F) {
                plateAnimSoundStage |= 8;
                mc.level.playLocalSound(x, y, z, ModSounds.PLATE_PAT_LOCK.get(), SoundSource.PLAYERS, 0.84F, 1.00F, false);
            }
        } else {
            if ((plateAnimSoundStage & 1) == 0 && t >= 0.13F) {
                plateAnimSoundStage |= 1;
                mc.level.playLocalSound(x, y, z, ModSounds.PLATE_VELCRO_RIP.get(), SoundSource.PLAYERS, 0.68F, 1.06F, false);
            }
            if ((plateAnimSoundStage & 2) == 0 && t >= 0.26F) {
                plateAnimSoundStage |= 2;
                mc.level.playLocalSound(x, y, z, ModSounds.PLATE_SLIDE_IN.get(), SoundSource.PLAYERS, 0.68F, 1.12F, false);
            }
        }
    }

    private static void captureCarrierAnchors(
            Matrix4f poseMatrix,
            PlateCarrierItem pc,
            ItemStack carrier,
            String modelKey,
            boolean visualFront,
            boolean visualBack,
            long now
    ) {
        Matrix4f proj = RenderSystem.getProjectionMatrix();
        if (Math.abs(proj.m33()) >= 0.001F) {
            return;
        }
        Matrix4f camModel = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poseMatrix);
        Matrix4f mvp = new Matrix4f(proj).mul(camModel);
        Vector4f centerCam = new Vector4f(0.0F, 6.0F / 16.0F, 0.0F, 1.0F).mul(camModel);
        Vector3f toCam = computeToCam(centerCam);

        PROJECTED_ANCHORS.clear();
        if (pc.supportsPlates()) {
            projectAnchor(ANCHOR_FRONT_PLATE, "gui.tacz_bnb.refit.node.front_plate",
                    0.0F, 7.8F, visualFront ? -3.9F : -3.2F,
                    PlateCarrierStorage.hasPlate(carrier, PlateCarrierStorage.SLOT_FRONT),
                    -20.0F, 10.0F, camModel, mvp, centerCam, toCam);
            projectAnchor(ANCHOR_BACK_PLATE, "gui.tacz_bnb.refit.node.back_plate",
                    0.0F, pc.getBackpackSlots() > 0 ? 8.4F : 7.8F, visualBack ? 3.7F : 2.9F,
                    PlateCarrierStorage.hasPlate(carrier, PlateCarrierStorage.SLOT_BACK),
                    162.0F, 12.0F, camModel, mvp, centerCam, toCam);
        }
        if (pc.getPouchSlots() > 0) {
            projectAnchor(ANCHOR_CARRIER_POUCHES, "gui.tacz_bnb.refit.node.pouches",
                    0.0F, 3.8F, visualFront ? -4.5F : -3.9F,
                    PlateCarrierStorage.getCarrierPouchFillMask(carrier) != 0,
                    -22.0F, 12.0F, camModel, mvp, centerCam, toCam);
        }
        if (pc.getBackpackSlots() > 0) {
            boolean packFilled = PlateCarrierStorage.getCarrierBackpackFilledCount(carrier) > 0;
            projectAnchor(ANCHOR_CARRIER_BACKPACK, "gui.tacz_bnb.armor_inspect.backpack",
                    0.0F, 4.2F, (visualBack ? 3.85F : 3.30F) + (packFilled ? 0.70F : 0.0F),
                    packFilled, 172.0F, 12.0F, camModel, mvp, centerCam, toCam);
        }
        float[] flagAnchor = FlagPatchRenderer.getAnchorPx(modelKey, visualFront);
        if (flagAnchor != null) {
            projectAnchor(ANCHOR_FLAG_PATCH, "gui.tacz_bnb.refit.node.flag_patch",
                    flagAnchor[0], flagAnchor[1], flagAnchor[2] - 0.18F,
                    PlateCarrierStorage.hasFlagPatch(carrier),
                    -10.0F, 8.0F, camModel, mvp, centerCam, toCam);
        }
        if (pc.supportsModules()) {
            projectAnchor(ANCHOR_SHOULDER_LEFT, "gui.tacz_bnb.refit.node.shoulder_left",
                    -6.3F, 11.4F, 0.0F, PlateCarrierStorage.hasLeftShoulderModule(carrier),
                    -34.0F, 14.0F, camModel, mvp, centerCam, toCam);
            projectAnchor(ANCHOR_SHOULDER_RIGHT, "gui.tacz_bnb.refit.node.shoulder_right",
                    6.3F, 11.4F, 0.0F, PlateCarrierStorage.hasRightShoulderModule(carrier),
                    34.0F, 14.0F, camModel, mvp, centerCam, toCam);
            projectAnchor(ANCHOR_GROIN, "gui.tacz_bnb.refit.node.groin",
                    0.0F, -0.3F, -3.0F, PlateCarrierStorage.hasGroinModule(carrier),
                    -18.0F, 14.0F, camModel, mvp, centerCam, toCam);
        }

        PROJECTED_ANCHORS.sort(Comparator.comparingDouble(ProjectedAnchor::depthZ));
        projectedFrameMs = now;
    }

    private static void captureChestRigAnchors(
            Matrix4f poseMatrix,
            ChestRigSpec spec,
            ItemStack rig,
            long now
    ) {
        Matrix4f proj = RenderSystem.getProjectionMatrix();
        if (Math.abs(proj.m33()) >= 0.001F) {
            return;
        }
        Matrix4f camModel = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poseMatrix);
        Matrix4f mvp = new Matrix4f(proj).mul(camModel);
        Vector4f centerCam = new Vector4f(0.0F, 6.2F / 16.0F, 0.0F, 1.0F).mul(camModel);
        Vector3f toCam = computeToCam(centerCam);

        PROJECTED_ANCHORS.clear();
        int mask = PlateCarrierStorage.getRigPouchFillMask(rig);
        int magSlots = Math.min(spec.magSlots(), spec.pouchSlots());
        boolean magFilled = false;
        for (int i = 0; i < magSlots; i++) {
            if ((mask & (1 << i)) != 0) {
                magFilled = true;
                break;
            }
        }
        projectAnchor(ANCHOR_RIG_MAG, "gui.tacz_bnb.rig.mag_pouches",
                0.0F, 4.4F, -4.1F, magFilled,
                -18.0F, 10.0F, camModel, mvp, centerCam, toCam);

        if (spec.pouchSlots() > magSlots) {
            boolean utilFilled = false;
            for (int i = magSlots; i < spec.pouchSlots(); i++) {
                if ((mask & (1 << i)) != 0) {
                    utilFilled = true;
                    break;
                }
            }
            if (spec.hasButtpack()) {
                projectAnchor(ANCHOR_RIG_UTILITY, "gui.tacz_bnb.rig.buttpack",
                        0.0F, 3.8F, utilFilled ? 4.1F : 3.6F, utilFilled,
                        164.0F, 12.0F, camModel, mvp, centerCam, toCam);
            } else {
                projectAnchor(ANCHOR_RIG_UTILITY, "gui.tacz_bnb.rig.utility_pouches",
                        -4.8F, 4.4F, -2.2F, utilFilled,
                        -42.0F, 10.0F, camModel, mvp, centerCam, toCam);
            }
        }

        if (spec.supportsFlagPatch() && spec.patchAnchorPx() != null) {
            float[] a = spec.patchAnchorPx();
            projectAnchor(ANCHOR_RIG_PATCH, "gui.tacz_bnb.refit.node.flag_patch",
                    a[0], a[1], a[2] - 0.18F, PlateCarrierStorage.hasFlagPatch(rig),
                    -10.0F, 8.0F, camModel, mvp, centerCam, toCam);
        }

        PROJECTED_ANCHORS.sort(Comparator.comparingDouble(ProjectedAnchor::depthZ));
        projectedFrameMs = now;
    }

    private static Vector3f computeToCam(Vector4f centerCam) {
        Vector3f toCam = new Vector3f(-centerCam.x(), -centerCam.y(), -centerCam.z());
        if (toCam.lengthSquared() < 1.0E-5F) {
            toCam.set(0.0F, 0.0F, 1.0F);
        } else {
            toCam.normalize();
        }
        return toCam;
    }

    private static void projectAnchor(
            int anchorId,
            String labelKey,
            float px,
            float py,
            float pz,
            boolean equipped,
            float focusYaw,
            float focusPitch,
            Matrix4f camModel,
            Matrix4f mvp,
            Vector4f centerCam,
            Vector3f toCam
    ) {
        float lx = px / 16.0F;
        float ly = py / 16.0F;
        float lz = pz / 16.0F;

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
                anchorId, labelKey, u, v, camPos.z(), facingDot, occluded, equipped, focusYaw, focusPitch
        ));
    }

    private static ItemStack resolveLiveStack(Minecraft mc, LocalPlayer player) {
        if (!exiting) {
            if (mode == Mode.PLATE_CARRIER && mc.screen instanceof PlateCarrierScreen pcs) {
                ItemStack menuStack = pcs.getMenu().getLiveHeldStack();
                if (!menuStack.isEmpty()) {
                    renderFallbackStack = menuStack.copy();
                    return menuStack;
                }
            } else if (mode == Mode.CHEST_RIG && mc.screen instanceof ChestRigScreen crs) {
                ItemStack menuStack = crs.getMenu().getLiveHeldStack();
                if (!menuStack.isEmpty()) {
                    renderFallbackStack = menuStack.copy();
                    return menuStack;
                }
            }
            ItemStack handStack = player.getItemInHand(activeHand);
            if (!handStack.isEmpty() && ((mode == Mode.PLATE_CARRIER && handStack.getItem() instanceof PlateCarrierItem)
                    || (mode == Mode.CHEST_RIG && handStack.getItem() instanceof ChestRigItem))) {
                renderFallbackStack = handStack.copy();
                return handStack;
            }
        }
        return renderFallbackStack;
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

    private static void renderArmFromShoulderToFist(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            PlayerRenderer playerRenderer,
            LocalPlayer player,
            HumanoidArm arm,
            float fistX,
            float fistY,
            float fistZ,
            float shoulderX,
            float shoulderY,
            float shoulderZ,
            float armWidthScale,
            float minLengthScale
    ) {
        float dx = fistX - shoulderX;
        float dy = fistY - shoulderY;
        float dz = fistZ - shoulderZ;
        float dist = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 1.0E-4F) {
            return;
        }
        float ux = dx / dist;
        float uy = dy / dist;
        float uz = dz / dist;

        // 精确逆解 Rx(xp) * Rz(zp) * (0, 1, 0) = (-sin(zp), cos(zp)cos(xp), cos(zp)sin(xp)) = (ux, uy, uz)
        float zpDeg = (float) Math.asin(Mth.clamp(-ux, -0.96F, 0.96F)) * Mth.RAD_TO_DEG;
        float xpDeg = (float) Math.atan2(uz, uy) * Mth.RAD_TO_DEG;
        float armLengthScale = Math.max(minLengthScale, (dist + 0.08F) / 0.665F);

        renderArmWithFistAt(poseStack, bufferSource, packedLight, playerRenderer, player, arm,
                fistX, fistY, fistZ, xpDeg, zpDeg, armWidthScale, armLengthScale);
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
            float zpDeg,
            float armWidthScale,
            float armLengthScale
    ) {
        int armSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;
        float xpRad = (float) Math.toRadians(xpDeg);
        float zpRad = (float) Math.toRadians(zpDeg);

        float localCenterX = -armSign * (1.0F / 16.0F) * armWidthScale;
        float localTipY = 0.54F * armLengthScale;
        float rotX = localCenterX * Mth.cos(zpRad) - localTipY * Mth.sin(zpRad);
        float rotY0 = localCenterX * Mth.sin(zpRad) + localTipY * Mth.cos(zpRad);
        float rotY = rotY0 * Mth.cos(xpRad);
        float rotZ = rotY0 * Mth.sin(xpRad);

        poseStack.pushPose();
        poseStack.translate(fistX - rotX, fistY - rotY, fistZ - rotZ);
        poseStack.mulPose(Axis.XP.rotationDegrees(xpDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(zpDeg));
        poseStack.scale(armWidthScale, armLengthScale, armWidthScale);
        poseStack.translate(armSign * (5.0F / 16.0F), -2.0F / 16.0F, 0.0F);
        if (arm == HumanoidArm.RIGHT) {
            playerRenderer.renderRightHand(poseStack, bufferSource, packedLight, player);
        } else {
            playerRenderer.renderLeftHand(poseStack, bufferSource, packedLight, player);
        }
        poseStack.popPose();
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / Math.max(1.0E-4F, edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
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
