package com.taczbastion.client.blast;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.blast.BlastNetwork;
import com.taczbastion.blast.BlastSounds;
import com.taczbastion.blast.GrenadeItem;
import com.taczbastion.blast.GrenadePouchBridge;
import com.taczbastion.blast.GrenadeSpec;
import com.taczbastion.client.model.BedrockModelManager;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderHandEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 战术投掷物 6 态第一人称与第三人称动画引擎：
 * - 支持两种无缝模式：手持投掷物精准蓄力/松握片温雷（左键高抛、右键低滚、反向键或 R 弹出握片）与快捷投掷（短按 X 自动收枪 -> 按携行层级速度掏雷 -> 拉环高抛 -> 顺滑抬枪回位）；
 * - 独立驱动 Bedrock 模型的 body / pin / spoon 骨骼（拔环位移隐藏、握片弹飞隐藏、燃烧瓶火芯摇曳）以及第一/第三人称双手联动；
 * - 温雷引信逼近引爆时叠加高频手部与镜头微颤，增强紧迫手感。
 */
public final class GrenadeAnimController {
    public static final byte STATE_IDLE = 0;
    public static final byte STATE_DRAW = 1;
    public static final byte STATE_PIN_PULL = 2;
    public static final byte STATE_HOLD_SAFE = 3;
    public static final byte STATE_COOKING = 4;
    public static final byte STATE_THROW_OVERHAND = 5;
    public static final byte STATE_THROW_UNDERHAND = 6;

    private static final long HELD_DRAW_MS = 100L;
    private static final long PIN_PULL_LEVER_MS = 250L;
    private static final long PIN_PULL_FRICTION_MS = 330L;
    private static final long PIN_PULL_MOLOTOV_MS = 360L;
    private static final long HELD_THROW_MS = 320L;
    private static final long QUICK_THROW_MS = 460L;
    private static final long SPOON_FLY_ANIM_MS = 150L;

    private static final long REMOTE_HOLD_TTL_MS = 12_000L;
    private static final long REMOTE_THROW_TTL_MS = 480L;

    private record RemotePose(
            byte animState,
            String modelKey,
            boolean underhand,
            long stateChangedMs,
            long lastUpdatedMs
    ) {
    }

    private static final Map<Integer, RemotePose> REMOTE_POSES = new ConcurrentHashMap<>();
    private static boolean renderingLocalArm = false;

    // 本地玩家状态机
    private static byte localState = STATE_IDLE;
    private static boolean quickThrowMode = false;
    private static boolean underhand = false;
    private static boolean pendingThrowOnPinComplete = false;
    private static boolean holdPacketSent = false;
    private static boolean pinSoundPlayed = false;
    private static boolean quickThrowPacketSent = false;
    private static boolean spoonEjectTriggered = false;
    private static String activeGrenadeId = "";
    @Nullable
    private static GrenadeSpec activeSpec = null;
    private static int lockedHotbarSlot = -1;

    private static long stateStartMs = 0L;
    private static long drawDurationMs = HELD_DRAW_MS;
    private static long pinPullDurationMs = PIN_PULL_LEVER_MS;
    private static long cookStartMs = 0L;
    private static long spoonEjectStartMs = 0L;
    private static int clientTickCounter = 0;

    // 温雷/拉环/挥臂镜头与手部微颤输出
    private static float tremorPitch = 0.0F;
    private static float tremorRoll = 0.0F;
    private static float tremorHandX = 0.0F;
    private static float tremorHandY = 0.0F;

    private GrenadeAnimController() {
    }

    // ==================== 公共查询与网络同步入口 ====================

    public static void handleRemotePose(int entityId, byte animState, String modelKey, boolean isUnderhand) {
        long now = Util.getMillis();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getId() == entityId) {
            if (animState == STATE_IDLE
                    && (localState == STATE_HOLD_SAFE || localState == STATE_COOKING || localState == STATE_PIN_PULL)) {
                // 服务端通知归零（如手中自爆或服务端校验取消），同步清空本地蓄力态
                resetLocalState();
            }
            return;
        }
        if (animState == STATE_IDLE || modelKey == null || modelKey.isEmpty()) {
            REMOTE_POSES.remove(entityId);
            return;
        }
        REMOTE_POSES.compute(entityId, (id, prev) -> {
            long changed = (prev != null && prev.animState() == animState && prev.modelKey().equals(modelKey))
                    ? prev.stateChangedMs()
                    : now;
            return new RemotePose(animState, modelKey, isUnderhand, changed, now);
        });
    }

    public static boolean isIdle() {
        return localState == STATE_IDLE;
    }

    public static byte getLocalState() {
        return localState;
    }

    public static boolean isQuickThrowMode() {
        return quickThrowMode && localState != STATE_IDLE;
    }

    public static boolean isUnderhand() {
        return underhand;
    }

    public static boolean isHoldingGrenadeCharge() {
        return !quickThrowMode && (localState == STATE_DRAW
                || localState == STATE_PIN_PULL
                || localState == STATE_HOLD_SAFE
                || localState == STATE_COOKING);
    }

    public static boolean isAnimatingLocalFirstPerson() {
        return !renderingLocalArm && localState != STATE_IDLE && activeSpec != null;
    }

    public static boolean isTakingOverMainHandRender() {
        if (!isAnimatingLocalFirstPerson()) {
            return false;
        }
        if (quickThrowMode) {
            return computeQuickThrowHolster(getLocalStateProgress(Util.getMillis())) > 0.88F;
        }
        return true;
    }

    public static void clearAll() {
        REMOTE_POSES.clear();
        resetLocalState();
        renderingLocalArm = false;
    }

    public static float getCameraTremorPitch() {
        return tremorPitch;
    }

    public static float getCameraTremorRoll() {
        return tremorRoll;
    }

    // ==================== 状态机触发接口 ====================

    public static boolean startHeldCharge(LocalPlayer player, @Nullable GrenadeSpec spec, int hotbarSlot, boolean isUnderhand) {
        if (player == null || spec == null || localState != STATE_IDLE) {
            return false;
        }
        long now = Util.getMillis();
        quickThrowMode = false;
        underhand = isUnderhand;
        activeSpec = spec;
        activeGrenadeId = spec.id();
        lockedHotbarSlot = hotbarSlot;
        pendingThrowOnPinComplete = false;
        holdPacketSent = false;
        pinSoundPlayed = false;
        quickThrowPacketSent = false;
        spoonEjectTriggered = false;
        cookStartMs = 0L;
        spoonEjectStartMs = 0L;

        drawDurationMs = HELD_DRAW_MS;
        pinPullDurationMs = pinDurationFor(spec);
        localState = STATE_DRAW;
        stateStartMs = now;

        holdPacketSent = true;
        sendAction(BlastNetwork.ACTION_START_HOLD, underhand, activeGrenadeId, 0);
        return true;
    }

    public static boolean startQuickThrow(LocalPlayer player, @Nullable GrenadePouchBridge.GrenadeSummary summary) {
        if (player == null || summary == null || localState != STATE_IDLE) {
            return false;
        }
        GrenadeSpec spec = summary.spec();
        if (spec == null) {
            return false;
        }
        long now = Util.getMillis();
        quickThrowMode = true;
        underhand = false;
        activeSpec = spec;
        activeGrenadeId = spec.id();
        lockedHotbarSlot = -1;
        pendingThrowOnPinComplete = true;
        holdPacketSent = false;
        pinSoundPlayed = false;
        quickThrowPacketSent = false;
        spoonEjectTriggered = false;
        cookStartMs = 0L;
        spoonEjectStartMs = 0L;

        drawDurationMs = summary.drawMs();
        pinPullDurationMs = pinDurationFor(spec);
        localState = STATE_DRAW;
        stateStartMs = now;
        return true;
    }

    public static boolean triggerReleaseSpoon(LocalPlayer player) {
        if (player == null || quickThrowMode || localState != STATE_HOLD_SAFE || activeSpec == null) {
            return false;
        }
        long now = Util.getMillis();
        localState = STATE_COOKING;
        stateStartMs = now;
        cookStartMs = now;
        spoonEjectStartMs = now;
        spoonEjectTriggered = true;

        // 服务端使用 sendEffectToTracking / playSound(player, ...) 仅同步周围玩家，本地玩家在此即时触发手感反馈
        GrenadeSpec.FuseType fuseType = activeSpec.fuseType();
        if (fuseType.hasSpoon()) {
            Vec3 handPos = computeRightHandWorldPos(player);
            BlastClientEffects.handleEffectPacket(
                    BlastNetwork.EFFECT_SPOON_EJECT,
                    handPos.x, handPos.y, handPos.z,
                    1.0F, 0.35F, 0xFBBF24
            );
        } else if (fuseType == GrenadeSpec.FuseType.IMPACT_GLASS) {
            player.playSound(BlastSounds.BLAST_MOLOTOV_IGNITE.get(), 0.45F, 1.35F);
            spawnHandEmbers(player, 7);
        }

        sendAction(BlastNetwork.ACTION_RELEASE_SPOON, underhand, activeGrenadeId, 0);
        return true;
    }

    public static void requestReleaseThrow(LocalPlayer player) {
        if (player == null || quickThrowMode || localState == STATE_IDLE) {
            return;
        }
        if (localState == STATE_THROW_OVERHAND || localState == STATE_THROW_UNDERHAND) {
            return;
        }
        if (localState == STATE_DRAW || localState == STATE_PIN_PULL) {
            pendingThrowOnPinComplete = true;
            return;
        }
        long now = Util.getMillis();
        int cookedTicks = 0;
        if (localState == STATE_COOKING
                && activeSpec != null
                && activeSpec.fuseType() != GrenadeSpec.FuseType.IMPACT_GLASS
                && cookStartMs > 0L) {
            cookedTicks = Math.max(1, (int) ((now - cookStartMs) / 50L));
        }
        beginThrow(player, underhand, cookedTicks);
    }

    public static void cancelSafeHold(LocalPlayer player) {
        if (localState == STATE_IDLE) {
            return;
        }
        if (quickThrowMode) {
            if (!quickThrowPacketSent) {
                resetLocalState();
            }
            return;
        }
        if (holdPacketSent && !activeGrenadeId.isEmpty()) {
            // 服务端在安全态下会安静取消；若已松握片/拉火温雷则按写实规则就地掉雷
            sendAction(BlastNetwork.ACTION_CANCEL, underhand, activeGrenadeId, 0);
        }
        resetLocalState();
    }

    // ==================== 客户端每 Tick 推进 ====================

    public static void tickClient() {
        clientTickCounter++;
        long now = Util.getMillis();
        pruneExpiredRemotePoses(now);

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            REMOTE_POSES.clear();
            resetLocalState();
            return;
        }
        if (!player.isAlive() || player.isSpectator()) {
            resetLocalState();
            return;
        }

        if (localState == STATE_IDLE || activeSpec == null) {
            decayTremor();
            return;
        }

        // 手持模式切槽、失去物品或打开界面时安全取消（若已温雷且仅余 1 枚导致主手在服务端预扣为空，不得触发紧急抛落）
        if (!quickThrowMode && (localState == STATE_DRAW
                || localState == STATE_PIN_PULL
                || localState == STATE_HOLD_SAFE
                || localState == STATE_COOKING)) {
            boolean wrongSlot = player.getInventory().selected != lockedHotbarSlot;
            ItemStack mainHeld = player.getMainHandItem();
            boolean notGrenade = (localState == STATE_COOKING)
                    ? (!mainHeld.isEmpty() && !(mainHeld.getItem() instanceof GrenadeItem))
                    : !(mainHeld.getItem() instanceof GrenadeItem);
            if (wrongSlot || notGrenade || mc.screen != null) {
                cancelSafeHold(player);
                return;
            }
        }

        long elapsed = now - stateStartMs;

        switch (localState) {
            case STATE_DRAW -> {
                decayTremor();
                if (elapsed >= drawDurationMs) {
                    localState = STATE_PIN_PULL;
                    stateStartMs = now;
                    pinSoundPlayed = false;
                }
            }
            case STATE_PIN_PULL -> {
                if (!pinSoundPlayed && elapsed >= (long) (pinPullDurationMs * 0.30F)) {
                    pinSoundPlayed = true;
                    // 服务端使用 playSound(player, ...) 排除本人，本地在此精准卡帧播放拉环/拉火/点火音效
                    playPinPullAudio(player, activeSpec);
                    if (activeSpec.fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS) {
                        spawnHandEmbers(player, 4);
                    }
                }
                // 拔环瞬间微弱顿挫镜头反馈
                float p = Mth.clamp(elapsed / (float) Math.max(1L, pinPullDurationMs), 0.0F, 1.0F);
                float pop = Mth.sin(Mth.clamp((p - 0.32F) / 0.30F, 0.0F, 1.0F) * Mth.PI);
                tremorPitch = -0.35F * pop;
                tremorRoll = 0.45F * pop;
                tremorHandX = 0.0F;
                tremorHandY = 0.0F;

                if (elapsed >= pinPullDurationMs) {
                    onPinPullFinished(player, now);
                }
            }
            case STATE_HOLD_SAFE -> {
                decayTremor();
            }
            case STATE_COOKING -> {
                GrenadeSpec.FuseType fuseType = activeSpec.fuseType();
                if (fuseType == GrenadeSpec.FuseType.IMPACT_GLASS) {
                    // 燃烧瓶点燃布芯后不会在手中按时自爆，持续冒出火星与火焰粒子等待投出
                    decayTremor();
                    if (clientTickCounter % 2 == 0) {
                        spawnHandEmbers(player, 2);
                    }
                } else {
                    float cookSec = Math.max(0.0F, (now - cookStartMs) / 1000.0F);
                    float fuseSec = Math.max(0.25F, activeSpec.effectiveFuseSeconds());
                    float frac = Mth.clamp(cookSec / fuseSec, 0.0F, 1.0F);
                    updateCookingTremor(now, frac);

                    if (clientTickCounter % 2 == 0) {
                        float remainSec = Math.max(0.0F, fuseSec - cookSec);
                        player.displayClientMessage(
                                Component.translatable("hud.tacz_bnb.grenade.cooking",
                                        String.format(Locale.ROOT, "%.1f", remainSec)),
                                true
                        );
                    }
                    if (fuseType == GrenadeSpec.FuseType.PULL_FRICTION && (clientTickCounter % 3 == 0)) {
                        spawnFrictionSmoke(player);
                    }
                    if (cookSec > fuseSec + 0.40F) {
                        resetLocalState();
                    }
                }
            }
            case STATE_THROW_OVERHAND, STATE_THROW_UNDERHAND -> {
                long dur = quickThrowMode ? QUICK_THROW_MS : HELD_THROW_MS;
                float p = Mth.clamp(elapsed / (float) dur, 0.0F, 1.0F);
                float whip = Mth.sin(Mth.clamp((p - 0.08F) / 0.26F, 0.0F, 1.0F) * Mth.PI);
                float sign = (localState == STATE_THROW_OVERHAND) ? 1.0F : -0.65F;
                tremorPitch = 1.10F * sign * whip;
                tremorRoll = -0.75F * whip;
                tremorHandX = 0.0F;
                tremorHandY = 0.0F;

                if (quickThrowMode && !quickThrowPacketSent && p >= 0.22F) {
                    quickThrowPacketSent = true;
                    sendAction(BlastNetwork.ACTION_QUICK_THROW, false, activeGrenadeId, 0);
                }
                if (elapsed >= dur) {
                    resetLocalState();
                }
            }
            default -> resetLocalState();
        }
    }

    private static void onPinPullFinished(LocalPlayer player, long now) {
        if (activeSpec == null) {
            resetLocalState();
            return;
        }
        if (quickThrowMode) {
            localState = STATE_THROW_OVERHAND;
            stateStartMs = now;
            quickThrowPacketSent = false;
            player.playSound(BlastSounds.GRENADE_THROW.get(), 0.68F, 1.08F);
            return;
        }
        if (pendingThrowOnPinComplete) {
            beginThrow(player, underhand, 0);
            return;
        }
        if (activeSpec.fuseType().cooksOnPinPull()) {
            // 拉发摩擦引信（67式 / 77-1 / RDG-2）拔环完成即点着引信，同步服务端启动权威倒计时
            localState = STATE_COOKING;
            stateStartMs = now;
            cookStartMs = now;
            sendAction(BlastNetwork.ACTION_RELEASE_SPOON, underhand, activeGrenadeId, 0);
            spawnFrictionSmoke(player);
            return;
        }
        if (activeSpec.fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS) {
            // 燃烧瓶在 PIN_PULL 阶段已点燃布芯，直接衔接至举火待投态（持续燃烧火星且不触发手中自爆），避免火芯熄灭或误显“按 R 放握片”
            localState = STATE_COOKING;
            stateStartMs = now;
            cookStartMs = now;
            sendAction(BlastNetwork.ACTION_RELEASE_SPOON, underhand, activeGrenadeId, 0);
            spawnHandEmbers(player, 3);
            return;
        }
        localState = STATE_HOLD_SAFE;
        stateStartMs = now;
        player.displayClientMessage(Component.translatable("hud.tacz_bnb.grenade.hold_safe"), true);
    }

    private static void beginThrow(LocalPlayer player, boolean isUnderhand, int cookedTicks) {
        localState = isUnderhand ? STATE_THROW_UNDERHAND : STATE_THROW_OVERHAND;
        stateStartMs = Util.getMillis();
        player.playSound(BlastSounds.GRENADE_THROW.get(), 0.65F, isUnderhand ? 0.90F : 1.08F);
        sendAction(BlastNetwork.ACTION_THROW, isUnderhand, activeGrenadeId, cookedTicks);
    }

    private static void resetLocalState() {
        localState = STATE_IDLE;
        quickThrowMode = false;
        underhand = false;
        pendingThrowOnPinComplete = false;
        holdPacketSent = false;
        pinSoundPlayed = false;
        quickThrowPacketSent = false;
        spoonEjectTriggered = false;
        activeGrenadeId = "";
        activeSpec = null;
        lockedHotbarSlot = -1;
        cookStartMs = 0L;
        spoonEjectStartMs = 0L;
        tremorPitch = 0.0F;
        tremorRoll = 0.0F;
        tremorHandX = 0.0F;
        tremorHandY = 0.0F;
    }

    private static void decayTremor() {
        tremorPitch *= 0.65F;
        tremorRoll *= 0.65F;
        tremorHandX *= 0.65F;
        tremorHandY *= 0.65F;
        if (Math.abs(tremorPitch) < 0.002F) {
            tremorPitch = 0.0F;
        }
        if (Math.abs(tremorRoll) < 0.002F) {
            tremorRoll = 0.0F;
        }
        if (Math.abs(tremorHandX) < 0.0002F) {
            tremorHandX = 0.0F;
        }
        if (Math.abs(tremorHandY) < 0.0002F) {
            tremorHandY = 0.0F;
        }
    }

    private static void updateCookingTremor(long now, float fuseFraction) {
        // 温雷前半段极轻微紧绷，后半段随剩余引信归零高频递增强烈微颤
        float ramp = Mth.clamp((fuseFraction - 0.18F) / 0.82F, 0.0F, 1.0F);
        float amp = 0.12F + 0.88F * ramp * ramp;
        double t = now * 0.001;
        float h1 = (float) Math.sin(t * 58.0) * 0.65F + (float) Math.sin(t * 97.0 + 1.1) * 0.35F;
        float h2 = (float) Math.cos(t * 67.0 + 0.7) * 0.60F + (float) Math.sin(t * 113.0) * 0.40F;

        tremorPitch = h1 * 0.42F * amp;
        tremorRoll = h2 * 0.56F * amp;
        tremorHandX = h2 * 0.0085F * amp;
        tremorHandY = h1 * 0.0075F * amp;
    }

    // ==================== 第一人称动画覆盖渲染 ====================

    public static boolean renderFirstPersonOverride(
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player
    ) {
        if (!isAnimatingLocalFirstPerson() || activeSpec == null) {
            return false;
        }
        // 原版空副手不触发 OFF_HAND 事件，因此统一取消 OFF_HAND 并在 MAIN_HAND 同时绘制双手与 3D 投掷物
        if (event.getHand() == InteractionHand.OFF_HAND) {
            event.setCanceled(true);
            return true;
        }

        long now = Util.getMillis();
        PoseStack poseStack = event.getPoseStack();
        HumanoidArm mainArm = player.getMainArm();
        HumanoidArm offArm = mainArm.getOpposite();
        float dirSign = (mainArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;

        float p = getLocalStateProgress(now);
        float holster = computeQuickThrowHolster(p);

        // 1) 渲染自定义投掷物与双手动作（在快捷投掷收枪完成或手持模式下显示）
        boolean showCustomRig = !quickThrowMode
                || (localState == STATE_DRAW && p >= 0.22F)
                || localState == STATE_PIN_PULL
                || (localState == STATE_THROW_OVERHAND && p <= 0.68F);

        if (showCustomRig) {
            renderFirstPersonGrenadeRig(poseStack, event, playerRenderer, player, mainArm, offArm, dirSign, p, now);
        }

        // 2) 控制主手原版/TACZ 物品：手持模式完全由本引擎接管；快捷模式顺滑压低收枪 -> 隐藏 -> 抬枪回位，杜绝“3只手”
        if (!quickThrowMode) {
            event.setCanceled(true);
            return true;
        }

        if (!event.getItemStack().isEmpty()) {
            if (holster > 0.88F) {
                event.setCanceled(true);
                return true;
            }
            poseStack.translate(0.0F, -1.08F * holster, -0.16F * holster);
            poseStack.mulPose(Axis.XP.rotationDegrees(-25.0F * holster));
        } else if (holster > 0.05F) {
            event.setCanceled(true);
        }
        return true;
    }

    private static float computeQuickThrowHolster(float p) {
        if (!quickThrowMode) {
            return 1.0F;
        }
        return switch (localState) {
            case STATE_DRAW -> smoothstep(0.00F, 0.42F, p);
            case STATE_PIN_PULL -> 1.0F;
            case STATE_THROW_OVERHAND, STATE_THROW_UNDERHAND -> 1.0F - smoothstep(0.56F, 1.00F, p);
            default -> 0.0F;
        };
    }

    private static void renderFirstPersonGrenadeRig(
            PoseStack poseStack,
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player,
            HumanoidArm mainArm,
            HumanoidArm offArm,
            float dirSign,
            float p,
            long now
    ) {
        if (activeSpec == null) {
            return;
        }
        // 主手持雷手臂参数（坐标框架与 ClientForgeEvents.renderFirstPersonArm 保持一致）
        float sx = 0.48F;
        float sy = -0.52F;
        float sz = -0.10F;
        float xpDeg = -58.0F;
        float ypDeg = 6.0F;
        float zpDeg = 24.0F;
        float extraGrenadePitch = 0.0F;
        float extraGrenadeYaw = -22.0F;
        float extraGrenadeRoll = 8.0F;
        boolean showGrenade = true;

        // 副手（左手拉环 / 打火机 / 辅助瞄准手）参数
        boolean showOffArm = false;
        float ox = 0.52F;
        float oy = -0.62F;
        float oz = -0.12F;
        float oxpDeg = -56.0F;
        float ozpDeg = 28.0F;

        // 骨骼控制参数
        boolean pinVisible = true;
        float pinPullT = 0.0F;
        boolean spoonVisible = activeSpec.fuseType() == GrenadeSpec.FuseType.LEVER_SPOON
                || activeSpec.fuseType() == GrenadeSpec.FuseType.IMPACT_HYBRID;
        float spoonFlyT = 0.0F;
        boolean molotovLit = false;

        boolean isMolotov = activeSpec.fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS;
        boolean isFriction = activeSpec.fuseType() == GrenadeSpec.FuseType.PULL_FRICTION;

        switch (localState) {
            case STATE_DRAW -> {
                float raise = quickThrowMode ? smoothstep(0.22F, 1.00F, p) : smoothstep(0.00F, 1.00F, p);
                float inv = 1.0F - raise;
                sx = 0.48F + 0.14F * inv;
                sy = -0.52F - (quickThrowMode ? 0.52F : 0.20F) * inv;
                sz = -0.10F + 0.08F * inv;
                xpDeg = -58.0F + 26.0F * inv;
                zpDeg = 24.0F - 10.0F * inv;
                extraGrenadeYaw = -22.0F * raise;
            }
            case STATE_PIN_PULL -> {
                float reach = smoothstep(0.00F, 0.34F, p);
                float yank = smoothstep(0.34F, 0.74F, p);
                float exit = smoothstep(0.74F, 1.00F, p);
                float brace = Mth.sin(Mth.clamp((p - 0.34F) / 0.34F, 0.0F, 1.0F) * Mth.PI);

                // 主手稳持投掷物向中线微倾，清晰呈现拉环与握片
                sx = 0.46F + 0.03F * brace;
                sy = -0.50F + 0.02F * brace;
                sz = -0.09F + 0.02F * brace;
                xpDeg = -60.0F + 4.0F * brace;
                zpDeg = 26.0F - 4.0F * brace;
                extraGrenadeYaw = -28.0F;
                extraGrenadeRoll = 12.0F;

                // 副手伸向拉环 -> 干脆向侧后方拉出 -> 顺势收手
                showOffArm = exit < 0.98F;
                if (isMolotov) {
                    // 燃烧瓶：左手伸至瓶口布条点火，轻微抖动后收回
                    float flick = Mth.sin(yank * Mth.PI * 2.0F) * 0.02F;
                    ox = 0.56F - 0.24F * reach + 0.28F * exit;
                    oy = -0.68F + 0.26F * reach + flick - 0.34F * exit;
                    oz = -0.06F - 0.08F * reach + 0.08F * exit;
                    oxpDeg = -34.0F - 30.0F * reach + 24.0F * exit;
                    ozpDeg = 12.0F + 24.0F * reach - 18.0F * exit;
                    molotovLit = p >= 0.45F;
                    pinVisible = true;
                } else if (isFriction) {
                    // 拉发式（67式 / 77-1 / RDG-2）：左手抓住底盖拉绳斜后方猛拽
                    ox = 0.56F - 0.22F * reach + 0.30F * yank + 0.22F * exit;
                    oy = -0.76F + 0.16F * reach - 0.10F * yank - 0.28F * exit;
                    oz = -0.06F - 0.06F * reach + 0.16F * yank;
                    oxpDeg = -32.0F - 24.0F * reach + 18.0F * yank + 20.0F * exit;
                    ozpDeg = 14.0F + 24.0F * reach - 20.0F * yank - 10.0F * exit;
                    pinPullT = yank;
                    pinVisible = p < 0.80F;
                } else {
                    // 握片保险销（美/俄/中现代手雷）：左手勾住拉环横向回拽
                    ox = 0.58F - 0.24F * reach + 0.34F * yank + 0.22F * exit;
                    oy = -0.66F + 0.18F * reach + 0.04F * yank - 0.32F * exit;
                    oz = -0.06F - 0.08F * reach + 0.18F * yank;
                    oxpDeg = -36.0F - 26.0F * reach + 16.0F * yank + 22.0F * exit;
                    ozpDeg = 14.0F + 26.0F * reach - 24.0F * yank - 10.0F * exit;
                    pinPullT = yank;
                    pinVisible = p < 0.78F;
                }
            }
            case STATE_HOLD_SAFE, STATE_COOKING -> {
                float enterT = smoothstep(0.00F, 1.00F, Math.min(1.0F, (now - stateStartMs) / 180.0F));
                float swayTime = (now % 100_000L) * 0.0024F;
                float swayX = Mth.sin(swayTime) * 0.008F;
                float swayY = Mth.cos(swayTime * 1.4F) * 0.006F;

                boolean cooking = (localState == STATE_COOKING);
                float tX = cooking ? tremorHandX : 0.0F;
                float tY = cooking ? tremorHandY : 0.0F;

                pinVisible = isMolotov;
                molotovLit = isMolotov && cooking;

                if (cooking && spoonEjectTriggered && spoonVisible) {
                    long sinceSpoon = now - spoonEjectStartMs;
                    if (sinceSpoon < SPOON_FLY_ANIM_MS) {
                        spoonFlyT = Mth.clamp(sinceSpoon / (float) SPOON_FLY_ANIM_MS, 0.0F, 1.0F);
                        spoonVisible = true;
                    } else {
                        spoonVisible = false;
                    }
                } else if (cooking && isFriction) {
                    spoonVisible = false;
                }

                if (!underhand) {
                    // 高抛蓄力：主手向右上后拉蓄力，副手略微前伸作战术瞄准引导手
                    sx = Mth.lerp(enterT, 0.46F, 0.62F) + swayX + tX;
                    sy = Mth.lerp(enterT, -0.50F, -0.34F) + swayY + tY;
                    sz = Mth.lerp(enterT, -0.09F, 0.05F);
                    xpDeg = Mth.lerp(enterT, -60.0F, -44.0F) + tY * 220.0F;
                    zpDeg = Mth.lerp(enterT, 26.0F, 8.0F) - tX * 260.0F;
                    extraGrenadePitch = -18.0F * enterT;
                    extraGrenadeYaw = -16.0F;
                    extraGrenadeRoll = -10.0F * enterT;

                    showOffArm = true;
                    ox = 0.56F - 0.04F * enterT - swayX * 0.6F;
                    oy = -0.78F + 0.18F * enterT + swayY * 0.6F;
                    oz = -0.14F - 0.08F * enterT;
                    oxpDeg = -58.0F - 14.0F * enterT;
                    ozpDeg = 12.0F + 6.0F * enterT;
                } else {
                    // 低手滚动蓄力：主手沉至右下，掌心微托向前准备低滚
                    sx = Mth.lerp(enterT, 0.46F, 0.52F) + swayX + tX;
                    sy = Mth.lerp(enterT, -0.50F, -0.76F) + swayY + tY;
                    sz = Mth.lerp(enterT, -0.09F, -0.06F);
                    xpDeg = Mth.lerp(enterT, -60.0F, -78.0F) + tY * 180.0F;
                    zpDeg = Mth.lerp(enterT, 26.0F, 18.0F);
                    extraGrenadePitch = 34.0F * enterT;
                    extraGrenadeYaw = -10.0F;
                    extraGrenadeRoll = 14.0F * enterT;
                }
            }
            case STATE_THROW_OVERHAND -> {
                pinVisible = isMolotov;
                molotovLit = isMolotov;
                spoonVisible = false;
                float wind = quickThrowMode ? smoothstep(0.00F, 0.14F, p) : 1.0F;
                float whip = smoothstep(0.10F, 0.30F, p);
                float follow = smoothstep(0.28F, 0.68F, p);

                // 高抛爆发甩臂：右上后蓄 -> 瞬间前甩跨中线 -> 顺势收臂离开视野
                sx = 0.60F - 0.44F * whip + 0.24F * follow;
                sy = -0.34F + 0.08F * wind - 0.28F * whip - 0.56F * follow;
                sz = 0.04F - 0.38F * whip + 0.26F * follow;
                xpDeg = -42.0F - 66.0F * whip + 32.0F * follow;
                zpDeg = 8.0F + 32.0F * whip - 20.0F * follow;
                extraGrenadePitch = -22.0F + 68.0F * whip;
                showGrenade = p < 0.25F;

                if (!quickThrowMode && p < 0.45F) {
                    float dropOff = smoothstep(0.00F, 0.45F, p);
                    showOffArm = true;
                    ox = 0.52F + 0.18F * dropOff;
                    oy = -0.60F - 0.42F * dropOff;
                    oz = -0.22F + 0.16F * dropOff;
                    oxpDeg = -72.0F + 34.0F * dropOff;
                    ozpDeg = 18.0F - 10.0F * dropOff;
                }
            }
            case STATE_THROW_UNDERHAND -> {
                pinVisible = isMolotov;
                molotovLit = isMolotov;
                spoonVisible = false;
                float toss = smoothstep(0.00F, 0.30F, p);
                float follow = smoothstep(0.30F, 0.88F, p);

                // 低滚钟摆前送：右下托送 -> 前上方轻抛 -> 顺势回落
                sx = 0.52F - 0.24F * toss + 0.22F * follow;
                sy = -0.76F + 0.34F * toss - 0.52F * follow;
                sz = -0.06F - 0.32F * toss + 0.24F * follow;
                xpDeg = -78.0F - 24.0F * toss + 42.0F * follow;
                zpDeg = 18.0F + 14.0F * toss - 14.0F * follow;
                extraGrenadePitch = 34.0F - 52.0F * toss;
                showGrenade = p < 0.26F;
            }
            default -> {
                return;
            }
        }

        // 绘制主手与锁定在掌心的 3D Bedrock 投掷物
        poseStack.pushPose();
        poseStack.translate(dirSign * sx, sy, sz);
        poseStack.mulPose(Axis.XP.rotationDegrees(xpDeg));
        poseStack.mulPose(Axis.YP.rotationDegrees(dirSign * ypDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(dirSign * zpDeg));

        poseStack.pushPose();
        poseStack.translate(dirSign * (5.0F / 16.0F), -2.0F / 16.0F, 0.0F);
        renderPlayerArm(poseStack, event, playerRenderer, player, mainArm);
        poseStack.popPose();

        if (showGrenade) {
            poseStack.pushPose();
            // 锚定在主手拳心前端，确保全程紧握绝不浮空错位
            poseStack.translate(-dirSign * 0.06F, 0.56F, 0.08F);
            poseStack.mulPose(Axis.XP.rotationDegrees(-xpDeg * 0.82F + extraGrenadePitch));
            poseStack.mulPose(Axis.YP.rotationDegrees(dirSign * extraGrenadeYaw));
            poseStack.mulPose(Axis.ZP.rotationDegrees(dirSign * extraGrenadeRoll));
            renderAnimatedGrenadeModel(
                    poseStack, event, activeSpec, dirSign,
                    pinVisible, pinPullT, spoonVisible, spoonFlyT, molotovLit, now
            );
            poseStack.popPose();
        }
        poseStack.popPose();

        // 绘制副手（拉环 / 点火 / 引导手）
        if (showOffArm) {
            float offDir = -dirSign;
            poseStack.pushPose();
            poseStack.translate(offDir * ox, oy, oz);
            poseStack.mulPose(Axis.XP.rotationDegrees(oxpDeg));
            poseStack.mulPose(Axis.ZP.rotationDegrees(offDir * ozpDeg));
            poseStack.translate(offDir * (5.0F / 16.0F), -2.0F / 16.0F, 0.0F);
            renderPlayerArm(poseStack, event, playerRenderer, player, offArm);
            poseStack.popPose();
        }
    }

    private static void renderAnimatedGrenadeModel(
            PoseStack poseStack,
            RenderHandEvent event,
            GrenadeSpec spec,
            float dirSign,
            boolean pinVisible,
            float pinPullT,
            boolean spoonVisible,
            float spoonFlyT,
            boolean molotovLit,
            long now
    ) {
        String modelKey = spec.id();
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);

        boolean isLongStick = "grenade_cn_type67".equals(modelKey);
        boolean isShortStick = "grenade_cn_type77_1".equals(modelKey);
        boolean isMolotov = "grenade_ru_molotov".equals(modelKey);
        boolean isCylindrical = !isLongStick && !isShortStick && !isMolotov
                && (spec.isSmoke() || spec.isFlash() || spec.isIncendiary()
                || spec.category() == GrenadeSpec.Category.THERMOBARIC
                || spec.category() == GrenadeSpec.Category.OFFENSIVE
                || "grenade_us_etmp".equals(modelKey)
                || "grenade_ru_rg42".equals(modelKey));

        float scale = isLongStick ? 0.72F
                : (isShortStick ? 0.78F
                : (isMolotov ? 0.76F
                : (isCylindrical ? 0.80F : 0.86F)));
        float gripYPx = isLongStick ? 3.2F
                : (isShortStick ? 2.8F
                : (isMolotov ? 3.0F
                : (isCylindrical ? 2.7F : 2.3F)));

        BedrockBone pinBone = model.getBone("pin");
        BedrockBone spoonBone = model.getBone("spoon");

        // 备份共享模型原始骨骼属性，渲染后严格还原
        boolean pinOrigVis = true;
        float pinOrigX = 0.0F, pinOrigY = 0.0F, pinOrigZ = 0.0F;
        float pinOrigSx = 1.0F, pinOrigSy = 1.0F, pinOrigSz = 1.0F;
        Quaternionf pinOrigRot = null;
        if (pinBone != null) {
            pinOrigVis = pinBone.visible;
            pinOrigX = pinBone.x;
            pinOrigY = pinBone.y;
            pinOrigZ = pinBone.z;
            pinOrigSx = pinBone.xScale;
            pinOrigSy = pinBone.yScale;
            pinOrigSz = pinBone.zScale;
            pinOrigRot = new Quaternionf(pinBone.rotation);
        }

        boolean spoonOrigVis = true;
        float spoonOrigX = 0.0F, spoonOrigY = 0.0F, spoonOrigZ = 0.0F;
        Quaternionf spoonOrigRot = null;
        if (spoonBone != null) {
            spoonOrigVis = spoonBone.visible;
            spoonOrigX = spoonBone.x;
            spoonOrigY = spoonBone.y;
            spoonOrigZ = spoonBone.z;
            spoonOrigRot = new Quaternionf(spoonBone.rotation);
        }

        try {
            if (pinBone != null) {
                pinBone.visible = pinVisible;
                if (pinVisible && isMolotov && molotovLit) {
                    float flicker = 1.0F + 0.14F * Mth.sin((now % 10_000L) * 0.035F);
                    pinBone.yScale = pinOrigSy * flicker;
                    pinBone.rotation.set(pinOrigRot).rotateZ(0.12F * Mth.sin((now % 10_000L) * 0.028F));
                } else if (pinVisible && pinPullT > 0.001F) {
                    if (spec.fuseType() == GrenadeSpec.FuseType.PULL_FRICTION) {
                        pinBone.y = pinOrigY - 3.6F * pinPullT;
                        pinBone.x = pinOrigX + dirSign * 1.4F * pinPullT;
                        pinBone.rotation.set(pinOrigRot).rotateX(0.45F * pinPullT);
                    } else {
                        pinBone.x = pinOrigX + dirSign * 3.8F * pinPullT;
                        pinBone.y = pinOrigY + 0.9F * pinPullT;
                        pinBone.z = pinOrigZ + 1.5F * pinPullT;
                        pinBone.rotation.set(pinOrigRot).rotateZ(dirSign * 0.90F * pinPullT);
                    }
                }
            }

            if (spoonBone != null) {
                spoonBone.visible = spoonVisible;
                if (spoonVisible && spoonFlyT > 0.001F) {
                    spoonBone.x = spoonOrigX - dirSign * 4.2F * spoonFlyT;
                    spoonBone.y = spoonOrigY + 5.0F * spoonFlyT - 2.2F * spoonFlyT * spoonFlyT;
                    spoonBone.z = spoonOrigZ - 1.8F * spoonFlyT;
                    spoonBone.rotation.set(spoonOrigRot).rotateZ(-dirSign * 3.2F * spoonFlyT);
                }
            }

            poseStack.pushPose();
            poseStack.scale(scale, scale, scale);
            poseStack.translate(0.0F, -gripYPx / 16.0F, 0.0F);
            RenderType rt = isMolotov
                    ? RenderType.entityTranslucent(texture)
                    : RenderType.entityCutoutNoCull(texture);
            model.renderToBuffer(
                    poseStack,
                    event.getMultiBufferSource().getBuffer(rt),
                    event.getPackedLight(),
                    OverlayTexture.NO_OVERLAY
            );
            poseStack.popPose();
        } finally {
            if (pinBone != null) {
                pinBone.visible = pinOrigVis;
                pinBone.x = pinOrigX;
                pinBone.y = pinOrigY;
                pinBone.z = pinOrigZ;
                pinBone.xScale = pinOrigSx;
                pinBone.yScale = pinOrigSy;
                pinBone.zScale = pinOrigSz;
                if (pinOrigRot != null) {
                    pinBone.rotation.set(pinOrigRot);
                }
            }
            if (spoonBone != null) {
                spoonBone.visible = spoonOrigVis;
                spoonBone.x = spoonOrigX;
                spoonBone.y = spoonOrigY;
                spoonBone.z = spoonOrigZ;
                if (spoonOrigRot != null) {
                    spoonBone.rotation.set(spoonOrigRot);
                }
            }
        }
    }

    private static void renderPlayerArm(
            PoseStack poseStack,
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player,
            HumanoidArm arm
    ) {
        renderingLocalArm = true;
        try {
            if (arm == HumanoidArm.RIGHT) {
                playerRenderer.renderRightHand(poseStack, event.getMultiBufferSource(), event.getPackedLight(), player);
            } else {
                playerRenderer.renderLeftHand(poseStack, event.getMultiBufferSource(), event.getPackedLight(), player);
            }
        } finally {
            renderingLocalArm = false;
        }
    }

    // ==================== 第三人称双手姿态（本地与远端玩家） ====================

    public static void applyThirdPersonArmPose(HumanoidModel<?> model, LivingEntity entity) {
        if (model == null || !(entity instanceof Player)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != entity && REMOTE_POSES.isEmpty()) {
            return;
        }
        long now = Util.getMillis();

        byte state;
        boolean isUnderhand;
        float progress;

        if (mc.player != null && entity == mc.player) {
            if (localState == STATE_IDLE) {
                return;
            }
            state = localState;
            isUnderhand = underhand;
            progress = getLocalStateProgress(now);
        } else {
            RemotePose remote = REMOTE_POSES.get(entity.getId());
            if (remote == null || remote.animState() == STATE_IDLE) {
                return;
            }
            long age = now - remote.lastUpdatedMs();
            boolean isThrow = (remote.animState() == STATE_THROW_OVERHAND || remote.animState() == STATE_THROW_UNDERHAND);
            if (age > (isThrow ? REMOTE_THROW_TTL_MS : REMOTE_HOLD_TTL_MS)) {
                REMOTE_POSES.remove(entity.getId());
                return;
            }
            state = remote.animState();
            isUnderhand = remote.underhand();
            long elapsed = Math.max(0L, now - remote.stateChangedMs());
            long approxDur = switch (state) {
                case STATE_DRAW -> 260L;
                case STATE_PIN_PULL -> 280L;
                case STATE_THROW_OVERHAND, STATE_THROW_UNDERHAND -> 340L;
                default -> 180L;
            };
            progress = Mth.clamp(elapsed / (float) approxDur, 0.0F, 1.0F);
        }

        HumanoidArm mainArmType = entity.getMainArm();
        ModelPart mainArm = (mainArmType == HumanoidArm.RIGHT) ? model.rightArm : model.leftArm;
        ModelPart offArm = (mainArmType == HumanoidArm.RIGHT) ? model.leftArm : model.rightArm;
        float dir = (mainArmType == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        float headPitchRad = Mth.clamp(model.head.xRot, -0.90F, 0.90F);

        switch (state) {
            case STATE_DRAW -> {
                float w = smoothstep(0.0F, 1.0F, progress);
                mainArm.xRot = Mth.lerp(w, mainArm.xRot, -0.88F);
                mainArm.yRot = Mth.lerp(w, mainArm.yRot, -0.35F * dir);
                mainArm.zRot = Mth.lerp(w, mainArm.zRot, 0.14F * dir);
            }
            case STATE_PIN_PULL -> {
                float reach = smoothstep(0.0F, 0.38F, progress);
                float yank = smoothstep(0.38F, 0.85F, progress);
                mainArm.xRot = -1.16F + headPitchRad * 0.25F;
                mainArm.yRot = -0.44F * dir;
                mainArm.zRot = 0.12F * dir;

                // 副手横跨胸前拉出保险环
                offArm.xRot = -1.12F + headPitchRad * 0.25F + 0.18F * yank;
                offArm.yRot = (0.52F * reach - 0.68F * yank) * dir;
                offArm.zRot = (-0.18F * reach - 0.24F * yank) * dir;
            }
            case STATE_HOLD_SAFE, STATE_COOKING -> {
                float enter = smoothstep(0.0F, 1.0F, progress);
                float shake = (state == STATE_COOKING)
                        ? Mth.sin((now % 10_000L) * 0.065F) * 0.045F
                        : 0.0F;
                if (!isUnderhand) {
                    // 高抛后拉蓄力，副手向前指向落点方向
                    mainArm.xRot = Mth.lerp(enter, -1.16F, -2.42F + headPitchRad * 0.55F) + shake;
                    mainArm.yRot = Mth.lerp(enter, -0.44F * dir, 0.20F * dir);
                    mainArm.zRot = Mth.lerp(enter, 0.12F * dir, 0.30F * dir) + shake * 0.6F;

                    offArm.xRot = Mth.lerp(enter, offArm.xRot, -1.32F + headPitchRad * 0.65F);
                    offArm.yRot = Mth.lerp(enter, offArm.yRot, 0.24F * dir);
                    offArm.zRot = Mth.lerp(enter, offArm.zRot, -0.06F * dir);
                } else {
                    // 低滚后摆蓄力
                    mainArm.xRot = Mth.lerp(enter, -1.16F, 0.44F) + shake;
                    mainArm.yRot = Mth.lerp(enter, -0.44F * dir, 0.10F * dir);
                    mainArm.zRot = Mth.lerp(enter, 0.12F * dir, 0.18F * dir);

                    offArm.xRot = Mth.lerp(enter, offArm.xRot, -0.58F + headPitchRad * 0.30F);
                    offArm.yRot = Mth.lerp(enter, offArm.yRot, 0.16F * dir);
                }
            }
            case STATE_THROW_OVERHAND -> {
                float whip = smoothstep(0.0F, 0.36F, progress);
                float recover = smoothstep(0.46F, 1.0F, progress);
                float thrownX = Mth.lerp(whip, -2.45F + headPitchRad * 0.55F, -0.48F + headPitchRad * 0.45F);
                float thrownY = Mth.lerp(whip, 0.20F * dir, -0.32F * dir);
                float thrownZ = Mth.lerp(whip, 0.30F * dir, -0.06F * dir);

                mainArm.xRot = Mth.lerp(recover, thrownX, mainArm.xRot);
                mainArm.yRot = Mth.lerp(recover, thrownY, mainArm.yRot);
                mainArm.zRot = Mth.lerp(recover, thrownZ, mainArm.zRot);

                float offTargetX = Mth.lerp(whip, -1.30F, -0.25F);
                offArm.xRot = Mth.lerp(recover, offTargetX, offArm.xRot);
            }
            case STATE_THROW_UNDERHAND -> {
                float swing = smoothstep(0.0F, 0.38F, progress);
                float recover = smoothstep(0.48F, 1.0F, progress);
                float thrownX = Mth.lerp(swing, 0.44F, -1.28F + headPitchRad * 0.45F);
                float thrownY = Mth.lerp(swing, 0.10F * dir, -0.18F * dir);

                mainArm.xRot = Mth.lerp(recover, thrownX, mainArm.xRot);
                mainArm.yRot = Mth.lerp(recover, thrownY, mainArm.yRot);
            }
            default -> {
            }
        }
    }

    // ==================== 内部辅助 ====================

    private static float getLocalStateProgress(long now) {
        long elapsed = Math.max(0L, now - stateStartMs);
        long duration = switch (localState) {
            case STATE_DRAW -> Math.max(1L, drawDurationMs);
            case STATE_PIN_PULL -> Math.max(1L, pinPullDurationMs);
            case STATE_THROW_OVERHAND, STATE_THROW_UNDERHAND -> quickThrowMode ? QUICK_THROW_MS : HELD_THROW_MS;
            default -> 180L;
        };
        return Mth.clamp(elapsed / (float) duration, 0.0F, 1.0F);
    }

    private static long pinDurationFor(GrenadeSpec spec) {
        return switch (spec.fuseType()) {
            case PULL_FRICTION -> PIN_PULL_FRICTION_MS;
            case IMPACT_GLASS -> PIN_PULL_MOLOTOV_MS;
            case LEVER_SPOON, IMPACT_HYBRID -> PIN_PULL_LEVER_MS;
        };
    }

    private static void playPinPullAudio(LocalPlayer player, GrenadeSpec spec) {
        switch (spec.fuseType()) {
            case PULL_FRICTION -> player.playSound(BlastSounds.GRENADE_FRICTION_PULL.get(), 0.72F, 1.0F);
            case IMPACT_GLASS -> player.playSound(BlastSounds.BLAST_MOLOTOV_IGNITE.get(), 0.42F, 1.40F);
            case LEVER_SPOON, IMPACT_HYBRID -> player.playSound(BlastSounds.GRENADE_PIN_PULL.get(), 0.75F, 1.0F);
        }
    }

    private static Vec3 computeRightHandWorldPos(LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
        if (right.lengthSqr() < 1.0e-4) {
            right = new Vec3(1.0, 0.0, 0.0);
        } else {
            right = right.normalize();
        }
        double sideSign = (player.getMainArm() == HumanoidArm.RIGHT) ? 1.0 : -1.0;
        return eye.add(look.scale(0.55)).add(right.scale(0.26 * sideSign)).add(0.0, -0.18, 0.0);
    }

    private static void spawnHandEmbers(LocalPlayer player, int count) {
        if (player.level() == null) {
            return;
        }
        Vec3 pos = computeRightHandWorldPos(player);
        for (int i = 0; i < count; i++) {
            double jx = (player.getRandom().nextDouble() - 0.5) * 0.08;
            double jy = player.getRandom().nextDouble() * 0.08;
            double jz = (player.getRandom().nextDouble() - 0.5) * 0.08;
            player.level().addParticle(
                    ParticleTypes.FLAME,
                    pos.x + jx, pos.y + 0.08 + jy, pos.z + jz,
                    jx * 0.15, 0.025 + jy * 0.15, jz * 0.15
            );
            if (i == 0) {
                player.level().addParticle(
                        ParticleTypes.SMOKE,
                        pos.x + jx, pos.y + 0.11 + jy, pos.z + jz,
                        0.0, 0.02, 0.0
                );
            }
        }
    }

    private static void spawnFrictionSmoke(LocalPlayer player) {
        if (player.level() == null) {
            return;
        }
        Vec3 pos = computeRightHandWorldPos(player);
        player.level().addParticle(
                ParticleTypes.SMOKE,
                pos.x, pos.y + 0.04, pos.z,
                (player.getRandom().nextDouble() - 0.5) * 0.015,
                0.022,
                (player.getRandom().nextDouble() - 0.5) * 0.015
        );
    }

    private static void sendAction(byte action, boolean isUnderhand, String grenadeId, int cookedTicks) {
        BlastNetwork.sendActionToServer(action, isUnderhand, grenadeId, cookedTicks);
    }

    private static void pruneExpiredRemotePoses(long now) {
        if (REMOTE_POSES.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Integer, RemotePose>> it = REMOTE_POSES.entrySet().iterator();
        while (it.hasNext()) {
            RemotePose pose = it.next().getValue();
            boolean isThrow = (pose.animState() == STATE_THROW_OVERHAND || pose.animState() == STATE_THROW_UNDERHAND);
            long ttl = isThrow ? REMOTE_THROW_TTL_MS : REMOTE_HOLD_TTL_MS;
            if (now - pose.lastUpdatedMs() > ttl) {
                it.remove();
            }
        }
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }
}
