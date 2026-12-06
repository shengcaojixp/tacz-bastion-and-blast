package com.taczbastion.client;

import com.taczbastion.BastionConfig;
import com.taczbastion.client.screen.TacticalWorkbenchScreen;
import com.taczbastion.workbench.ArmorWorkbenchBlock;
import com.taczbastion.workbench.WorkbenchStation;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 沉浸式工作台电影级运镜与本地实时台面预览状态控制器：
 * - 入镜走 520ms 柔和二次贝塞尔推轨与极轻压弯，退镜 320ms 平滑归位；
 * - 驻留期间提供中长焦视野压缩（FOV -12°~-16°）、低俯角英雄构图、多频呼吸与手持微漂移、
 *   光标弹簧微跟随，以及选配/打造微冲量反馈；
 * - 保留滚轮推拉景别特写、视线防穿墙裁剪与受击自动退出兜底，并在关闭界面后立即恢复默认台面。
 */
public final class WorkbenchCameraController {
    private static final long ENTER_DURATION_MS = 520L;
    private static final long EXIT_DURATION_MS = 320L;
    private static final long POP_ANIM_MS = 180L;
    private static final long SELECT_IMPULSE_MS = 220L;
    private static final long CRAFT_IMPULSE_MS = 320L;

    public record CameraPose(Vec3 position, float yaw, float pitch, float roll) {
    }

    private static boolean active = false;
    private static BlockPos benchPos = null;
    private static WorkbenchStation benchStation = WorkbenchStation.ARMOR;
    private static Direction benchFacing = Direction.NORTH;

    @Nullable
    private static Vec3 entryStartPos = null;
    private static long sessionStartMs = 0L;
    private static long lastPoseMs = 0L;

    private static float blendStart = 0.0F;
    private static float targetBlend = 0.0F;
    private static long transitionStartMs = 0L;
    private static long transitionDurationMs = ENTER_DURATION_MS;

    private static float smoothedZoom = 0.0F;
    private static float targetZoom = 0.0F;
    private static float targetCursorNx = 0.0F;
    private static float targetCursorNy = 0.0F;
    private static float smoothCursorNx = 0.0F;
    private static float smoothCursorNy = 0.0F;
    private static float currentRoll = 0.0F;
    private static float lastKnownHealth = -1.0F;

    private static long selectImpulseMs = 0L;
    private static ItemStack localPreviewStack = ItemStack.EMPTY;
    private static float localPreviewYaw = -24.0F;
    private static float localPreviewPitch = 0.0F;
    private static long localPreviewChangedMs = 0L;
    private static long localCraftPulseMs = 0L;
    private static float projectedAnchorU = 0.36F;
    private static float projectedAnchorV = 0.54F;
    private static long projectedAnchorMs = 0L;

    private WorkbenchCameraController() {
    }

    public static void openSession(BlockPos pos, WorkbenchStation station, Direction facing) {
        if (!BastionConfig.isImmersiveWorkbenchCamera()) {
            return;
        }
        long now = Util.getMillis();
        float cur = currentRawBlend();
        boolean wasActive = active;
        active = true;
        benchPos = pos;
        benchStation = station;
        benchFacing = (facing != null && facing.getAxis().isHorizontal()) ? facing : Direction.NORTH;
        if (!wasActive || cur <= 0.01F) {
            entryStartPos = null;
            sessionStartMs = now;
            lastPoseMs = now;
            targetCursorNx = 0.0F;
            targetCursorNy = 0.0F;
            smoothCursorNx = 0.0F;
            smoothCursorNy = 0.0F;
            currentRoll = 0.0F;
        }
        blendStart = cur;
        targetBlend = 1.0F;
        transitionStartMs = now;
        transitionDurationMs = Math.max(120L, (long) (ENTER_DURATION_MS * (1.0F - cur)));
        targetZoom = 0.0F;
        smoothedZoom = 0.0F;

        Minecraft mc = Minecraft.getInstance();
        lastKnownHealth = mc.player != null ? mc.player.getHealth() : -1.0F;
    }

    public static void beginExit() {
        clearLocalPreview();
        if (!active) {
            return;
        }
        float cur = currentRawBlend();
        if (cur <= 0.001F) {
            resetCameraOnly();
            return;
        }
        blendStart = cur;
        targetBlend = 0.0F;
        transitionStartMs = Util.getMillis();
        transitionDurationMs = Math.max(90L, (long) (EXIT_DURATION_MS * cur));
    }

    public static void reset() {
        clearLocalPreview();
        resetCameraOnly();
    }

    private static void resetCameraOnly() {
        active = false;
        benchPos = null;
        entryStartPos = null;
        blendStart = 0.0F;
        targetBlend = 0.0F;
        smoothedZoom = 0.0F;
        targetZoom = 0.0F;
        targetCursorNx = 0.0F;
        targetCursorNy = 0.0F;
        smoothCursorNx = 0.0F;
        smoothCursorNy = 0.0F;
        currentRoll = 0.0F;
        selectImpulseMs = 0L;
        lastKnownHealth = -1.0F;
        projectedAnchorMs = 0L;
    }

    public static void clearLocalPreview() {
        localPreviewStack = ItemStack.EMPTY;
        localPreviewChangedMs = 0L;
        localCraftPulseMs = 0L;
        projectedAnchorMs = 0L;
    }

    public static void updateLocalPreview(ItemStack stack, float yaw, float pitch) {
        ItemStack normalized = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        boolean changed = normalized.isEmpty() != localPreviewStack.isEmpty()
                || (!normalized.isEmpty() && !ItemStack.isSameItemSameTags(localPreviewStack, normalized));
        localPreviewStack = normalized;
        localPreviewYaw = yaw;
        localPreviewPitch = pitch;
        if (changed) {
            localPreviewChangedMs = Util.getMillis();
        }
    }

    public static void triggerSelectImpulse() {
        selectImpulseMs = Util.getMillis();
    }

    public static void triggerLocalCraftPulse() {
        if (!localPreviewStack.isEmpty()) {
            localCraftPulseMs = Util.getMillis();
        }
    }

    public static void setCursorLook(float nx, float ny) {
        targetCursorNx = Mth.clamp(nx, -1.0F, 1.0F);
        targetCursorNy = Mth.clamp(ny, -1.0F, 1.0F);
    }

    public static void adjustZoom(double scrollDelta) {
        if (!active || targetBlend <= 0.5F) {
            return;
        }
        float step = scrollDelta > 0 ? 0.14F : -0.14F;
        targetZoom = Mth.clamp(targetZoom + step, 0.0F, 1.0F);
    }

    public static float getZoomRatio() {
        return smoothedZoom;
    }

    public static float getEnterProgress() {
        return currentRawBlend();
    }

    public static float getCurrentRoll() {
        return active ? currentRoll : 0.0F;
    }

    public static double getFovDelta() {
        if (!active) {
            return 0.0D;
        }
        float blend = currentRawBlend();
        return -12.0D * blend - 4.0D * smoothedZoom * blend;
    }

    public static boolean isViewing(@Nullable BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        return pos != null && active && benchPos != null && benchPos.equals(pos)
                && mc.screen instanceof TacticalWorkbenchScreen
                && !localPreviewStack.isEmpty();
    }

    public static ItemStack getLocalPreviewStack() {
        return localPreviewStack;
    }

    public static float getLocalPreviewYaw() {
        return localPreviewYaw;
    }

    public static float getLocalPreviewPitch() {
        return localPreviewPitch;
    }

    public static long getLocalPreviewChangedMs() {
        return localPreviewChangedMs;
    }

    public static long getLocalCraftPulseMs() {
        return localCraftPulseMs;
    }

    public static long getPopAnimMs() {
        return POP_ANIM_MS;
    }

    public static void updateProjectedAnchor(float u, float v) {
        projectedAnchorU = Mth.clamp(u, -0.2F, 1.2F);
        projectedAnchorV = Mth.clamp(v, -0.2F, 1.2F);
        projectedAnchorMs = Util.getMillis();
    }

    public static boolean hasFreshProjectedAnchor() {
        return projectedAnchorMs > 0L && (Util.getMillis() - projectedAnchorMs) < 250L;
    }

    public static float getProjectedAnchorU() {
        return projectedAnchorU;
    }

    public static float getProjectedAnchorV() {
        return projectedAnchorV;
    }

    public static boolean isCameraControlling() {
        if (!active) {
            return false;
        }
        return currentRawBlend() > 0.001F || targetBlend > 0.5F;
    }

    public static boolean isImmersiveScreenOpen() {
        Minecraft mc = Minecraft.getInstance();
        return mc.screen instanceof TacticalWorkbenchScreen ts && ts.isImmersiveMode();
    }

    public static void tickClient() {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (mc.screen instanceof TacticalWorkbenchScreen ts && ts.isImmersiveMode()) {
            if (player == null || !player.isAlive() || player.hurtTime > 0
                    || (lastKnownHealth >= 0.0F && player.getHealth() < lastKnownHealth - 0.1F)) {
                beginExit();
                if (player != null) {
                    player.closeContainer();
                } else {
                    mc.setScreen(null);
                }
                return;
            }
            lastKnownHealth = player.getHealth();
        } else if (targetBlend > 0.5F) {
            beginExit();
        }

        if (targetBlend <= 0.0F && currentRawBlend() <= 0.001F) {
            resetCameraOnly();
        }
    }

    private static float currentRawBlend() {
        if (!active) {
            return 0.0F;
        }
        long elapsed = Math.max(0L, Util.getMillis() - transitionStartMs);
        float p = transitionDurationMs <= 0L ? 1.0F : Mth.clamp(elapsed / (float) transitionDurationMs, 0.0F, 1.0F);
        float eased;
        if (targetBlend > blendStart) {
            float inv = 1.0F - p;
            eased = 1.0F - inv * inv * inv * inv * inv; // 5 次方丝滑缓入定格
        } else {
            eased = p * p * (3.0F - 2.0F * p);
        }
        return Mth.lerp(eased, blendStart, targetBlend);
    }

    @Nullable
    public static CameraPose computeCameraPose(Camera baseCamera) {
        if (!active || benchPos == null) {
            currentRoll = 0.0F;
            return null;
        }
        float t = currentRawBlend();
        if (t <= 0.001F) {
            if (targetBlend <= 0.0F) {
                resetCameraOnly();
            }
            currentRoll = 0.0F;
            return null;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return null;
        }

        long now = Util.getMillis();
        float dt = lastPoseMs > 0L ? Mth.clamp((now - lastPoseMs) / 1000.0F, 0.001F, 0.05F) : 0.016F;
        lastPoseMs = now;

        float zoomAlpha = 1.0F - (float) Math.exp(-dt * 11.0D);
        smoothedZoom += (targetZoom - smoothedZoom) * zoomAlpha;
        float cursorAlpha = 1.0F - (float) Math.exp(-dt * 7.5D);
        smoothCursorNx += (targetCursorNx - smoothCursorNx) * cursorAlpha;
        smoothCursorNy += (targetCursorNy - smoothCursorNy) * cursorAlpha;

        if (entryStartPos == null) {
            entryStartPos = baseCamera.getPosition();
        }

        Direction facing = benchFacing;
        Direction auxDir = ArmorWorkbenchBlock.getAuxDirection(facing);
        Direction rightOfViewer = facing.getCounterClockWise();

        double cx = benchPos.getX() + 0.5D;
        double cz = benchPos.getZ() + 0.5D;
        if (benchStation == WorkbenchStation.ARMOR) {
            cx += auxDir.getStepX() * 0.5D;
            cz += auxDir.getStepZ() * 0.5D;
        }
        Vec3 benchCenter = new Vec3(cx, benchPos.getY() + 0.96D, cz);

        double fwdX = facing.getStepX();
        double fwdZ = facing.getStepZ();
        double rightX = rightOfViewer.getStepX();
        double rightZ = rightOfViewer.getStepZ();

        float z = Mth.clamp(smoothedZoom, 0.0F, 1.0F);
        double dist;
        double height;
        double camRight;
        double lookRight;
        double lookY;
        if (benchStation == WorkbenchStation.ARMOR) {
            dist = Mth.lerp(z, 1.88D, 1.02D);
            height = Mth.lerp(z, 0.48D, 0.26D);
            camRight = Mth.lerp(z, 0.28D, 0.10D);
            lookRight = Mth.lerp(z, 0.44D, 0.18D);
            lookY = benchPos.getY() + Mth.lerp(z, 1.09D, 1.11D);
        } else {
            dist = Mth.lerp(z, 1.38D, 0.78D);
            height = Mth.lerp(z, 0.42D, 0.24D);
            camRight = Mth.lerp(z, 0.22D, 0.08D);
            lookRight = Mth.lerp(z, 0.34D, 0.14D);
            lookY = benchPos.getY() + Mth.lerp(z, 1.02D, 1.06D);
        }

        // 多频自然呼吸 + 手持微漂移（随入镜权重平滑激活）
        float idleNorm = Mth.clamp((t - 0.35F) / 0.65F, 0.0F, 1.0F);
        float idleWeight = idleNorm * idleNorm * (3.0F - 2.0F * idleNorm);
        double sec = (now - sessionStartMs) / 1000.0D;
        double breathWave = Math.sin(sec * 1.396D);
        double swayWave = Math.sin(sec * 0.826D + 0.7D) * 0.72D + Math.sin(sec * 0.556D) * 0.28D;
        double rollWave = Math.sin(sec * 0.680D + 1.1D);

        double breathY = 0.0085D * breathWave * idleWeight;
        double driftLat = (0.0110D * swayWave + 0.0250D * smoothCursorNx) * idleWeight;

        // 切选微俯推冲量 & 打造瞬态反馈
        float selectPitch = 0.0F;
        double selectForward = 0.0D;
        if (selectImpulseMs > 0L) {
            long age = Math.max(0L, now - selectImpulseMs);
            if (age < SELECT_IMPULSE_MS) {
                float p = age / (float) SELECT_IMPULSE_MS;
                float imp = Mth.sin(p * Mth.PI) * (1.0F - p * 0.35F);
                selectPitch = -0.22F * imp;
                selectForward = 0.020D * imp;
            }
        }

        float craftPitch = 0.0F;
        float craftRoll = 0.0F;
        if (localCraftPulseMs > 0L) {
            long age = Math.max(0L, now - localCraftPulseMs);
            if (age < CRAFT_IMPULSE_MS) {
                float p = age / (float) CRAFT_IMPULSE_MS;
                float damp = Mth.sin(p * Mth.PI) * (1.0F - p * 0.40F);
                craftPitch = 0.42F * damp;
                craftRoll = 0.28F * Mth.sin(p * Mth.TWO_PI) * (1.0F - p);
            }
        }

        Vec3 desiredCam = new Vec3(
                benchCenter.x + fwdX * (dist - selectForward) + rightX * (camRight + driftLat),
                benchCenter.y + height + breathY,
                benchCenter.z + fwdZ * (dist - selectForward) + rightZ * (camRight + driftLat)
        );
        Vec3 rayOrigin = benchCenter.add(0.0D, 0.12D, 0.0D);
        desiredCam = clipAgainstWorld(mc, rayOrigin, desiredCam, auxDir);

        Vec3 lookTarget = new Vec3(
                benchCenter.x + rightX * lookRight,
                lookY,
                benchCenter.z + rightZ * lookRight
        );
        double dx = lookTarget.x - desiredCam.x;
        double dy = lookTarget.y - desiredCam.y;
        double dz = lookTarget.z - desiredCam.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);

        float yawFollow = smoothCursorNx * 1.35F * idleWeight;
        float pitchFollow = smoothCursorNy * 0.70F * idleWeight;
        float breathPitch = (float) (-0.20D * breathWave) * idleWeight;
        float driftYaw = (float) (0.26D * swayWave) * idleWeight;

        float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz)) + yawFollow + driftYaw;
        float targetPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.max(1.0E-4D, horiz)))
                + pitchFollow + breathPitch + selectPitch + craftPitch;

        Vec3 blendedPos;
        if (targetBlend > blendStart && entryStartPos != null) {
            Vec3 mid = entryStartPos.lerp(desiredCam, 0.5D);
            Vec3 ctrl = mid.add(rightX * 0.28D, 0.14D, rightZ * 0.28D);
            double inv = 1.0D - t;
            Vec3 bezier = entryStartPos.scale(inv * inv)
                    .add(ctrl.scale(2.0D * inv * t))
                    .add(desiredCam.scale(t * t));
            blendedPos = clipAgainstWorld(mc, rayOrigin, bezier, auxDir);
        } else {
            blendedPos = baseCamera.getPosition().lerp(desiredCam, t);
        }

        float baseYaw = baseCamera.getYRot();
        float basePitch = baseCamera.getXRot();
        float blendedYaw = baseYaw + Mth.wrapDegrees(targetYaw - baseYaw) * t;
        float blendedPitch = Mth.lerp(t, basePitch, targetPitch);

        float entryBankRoll = (targetBlend > blendStart && t < 0.999F)
                ? (-1.35F * Mth.sin(t * Mth.PI) * (1.0F - t * 0.35F))
                : 0.0F;
        float idleRoll = (float) (0.22D * rollWave) * idleWeight;
        currentRoll = entryBankRoll + idleRoll + craftRoll * t;

        return new CameraPose(blendedPos, blendedYaw, blendedPitch, currentRoll);
    }

    private static Vec3 clipAgainstWorld(Minecraft mc, Vec3 rayOrigin, Vec3 desired, Direction auxDir) {
        if (mc.level == null || mc.player == null) {
            return desired;
        }
        BlockHitResult hit = mc.level.clip(new ClipContext(
                rayOrigin, desired, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.BLOCK && !isBenchBlock(hit.getBlockPos(), auxDir)) {
            double hitDist = hit.getLocation().distanceTo(rayOrigin);
            double desiredDist = desired.distanceTo(rayOrigin);
            if (desiredDist > 1.0E-4D && hitDist < desiredDist) {
                double safeDist = Math.max(0.55D, hitDist - 0.22D);
                return rayOrigin.add(desired.subtract(rayOrigin).scale(safeDist / desiredDist));
            }
        }
        return desired;
    }

    private static boolean isBenchBlock(BlockPos hitPos, Direction auxDir) {
        if (benchPos == null) {
            return false;
        }
        if (hitPos.equals(benchPos)) {
            return true;
        }
        return benchStation == WorkbenchStation.ARMOR && hitPos.equals(benchPos.relative(auxDir));
    }
}
