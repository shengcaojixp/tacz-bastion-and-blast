package com.taczbastion.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.api.client.BastionClientApi;
import com.taczbastion.client.blast.BlastClientEffects;
import com.taczbastion.client.blast.DetonatorAnimController;
import com.taczbastion.client.blast.EntrenchAnimController;
import com.taczbastion.client.blast.GrenadeAnimController;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端 Forge 事件处理：
 * 1. 抵消防弹衣负重移速惩罚带来的原版 FOV 视角缩放（保留疾跑、开镜等其他 FOV 变化）；
 * 2. 在插板补充期间为第一人称提供轻微俯仰/倾角晃动与副手避让，增强 COD:MW 式插板手感。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientForgeEvents {
    private static final String MOD_MODIFIER_PREFIX = "tacz_bnb:";
    private static final long HEADSHOT_FLINCH_DURATION_MS = 280L;
    private static long headshotFlinchStartMs = 0L;
    private static float headshotFlinchPitch = 0.0F;
    private static float headshotFlinchRoll = 0.0F;

    private ClientForgeEvents() {
    }

    /**
     * 触发被爆头/头盔受击时的第一人称视角冲击回抖；头盔装有配重袋/电池包时减震 50%。
     */
    public static void triggerHeadshotFlinch(boolean helmetProtected, int hitSideSign) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        float damp = 1.0F;
        if (player != null) {
            ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
            if (helmet.getItem() instanceof TacticalHelmetItem) {
                if (!HelmetStorage.getModule(helmet, HelmetStorage.SLOT_COUNTERWEIGHT).isEmpty()) {
                    damp *= 0.50F;
                }
                if (helmetProtected && HelmetStorage.hasVisor(helmet) && HelmetStorage.isVisorDown(helmet)) {
                    HelmetModuleSpec visorSpec = HelmetModuleSpec.of(
                            HelmetStorage.getModule(helmet, HelmetStorage.SLOT_VISOR));
                    if (visorSpec != null) {
                        damp *= visorSpec.visorFlinchFactor();
                    }
                }
            }
        }
        float basePitch = helmetProtected ? 1.15F : 1.85F;
        float baseRoll = helmetProtected ? 0.65F : 0.95F;
        int sign = hitSideSign == 0 ? 1 : (hitSideSign > 0 ? 1 : -1);
        headshotFlinchStartMs = System.currentTimeMillis();
        headshotFlinchPitch = basePitch * damp;
        headshotFlinchRoll = sign * baseRoll * damp;
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        headshotFlinchStartMs = 0L;
        headshotFlinchPitch = 0.0F;
        headshotFlinchRoll = 0.0F;
        WorkbenchCameraController.reset();
        HelmetInspectController.reset();
        ArmorInspectController.reset();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            headshotFlinchStartMs = 0L;
            headshotFlinchPitch = 0.0F;
            headshotFlinchRoll = 0.0F;
            WorkbenchCameraController.reset();
            HelmetInspectController.reset();
            ArmorInspectController.reset();
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            WorkbenchCameraController.tickClient();
            HelmetInspectController.tickClient();
            ArmorInspectController.tickClient();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if ((WorkbenchCameraController.isCameraControlling()
                || HelmetInspectController.isCameraControlling()
                || ArmorInspectController.isCameraControlling())
                && event.getEntity() == mc.player) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (!WorkbenchCameraController.isImmersiveScreenOpen()
                && !HelmetInspectController.isImmersiveScreenOpen()
                && !ArmorInspectController.isImmersiveScreenOpen()) {
            return;
        }
        var type = event.getOverlay();
        if (type == VanillaGuiOverlay.HOTBAR.type()
                || type == VanillaGuiOverlay.EXPERIENCE_BAR.type()
                || type == VanillaGuiOverlay.PLAYER_HEALTH.type()
                || type == VanillaGuiOverlay.ARMOR_LEVEL.type()
                || type == VanillaGuiOverlay.FOOD_LEVEL.type()
                || type == VanillaGuiOverlay.AIR_LEVEL.type()
                || type == VanillaGuiOverlay.CROSSHAIR.type()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onComputeFovModifier(ComputeFovModifierEvent event) {
        float shockFov = BlastClientEffects.getShockwaveFovModifier();
        if (shockFov > 1.001F) {
            event.setNewFovModifier(event.getNewFovModifier() * shockFov);
        }
        float gasFov = BlastClientEffects.getGasDistortionFovModifier();
        if (Math.abs(gasFov - 1.0F) > 0.001F) {
            event.setNewFovModifier(event.getNewFovModifier() * gasFov);
        }

        Player player = event.getPlayer();
        AttributeInstance speedAttr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speedAttr == null) {
            return;
        }

        // 统计本模组所有装备负重减速（不限于防弹衣/弹挂，兼容未来一切 tacz_bnb:* 穿戴减速）
        boolean hasModSlow = false;
        double base = speedAttr.getBaseValue();
        for (AttributeModifier mod : speedAttr.getModifiers(AttributeModifier.Operation.ADDITION)) {
            if (isModSlowModifier(mod)) {
                hasModSlow = true;
            } else {
                base += mod.getAmount();
            }
        }
        double multBase = 1.0;
        for (AttributeModifier mod : speedAttr.getModifiers(AttributeModifier.Operation.MULTIPLY_BASE)) {
            if (isModSlowModifier(mod)) {
                hasModSlow = true;
            } else {
                multBase += mod.getAmount();
            }
        }
        double speedWithoutModGear = base * multBase;
        for (AttributeModifier mod : speedAttr.getModifiers(AttributeModifier.Operation.MULTIPLY_TOTAL)) {
            if (isModSlowModifier(mod)) {
                hasModSlow = true;
            } else {
                speedWithoutModGear *= (1.0 + mod.getAmount());
            }
        }
        if (!hasModSlow) {
            return;
        }

        double currentSpeed = speedAttr.getValue();
        double walkSpeed = player.getAbilities().getWalkingSpeed();
        if (walkSpeed <= 1.0e-5 || Double.isNaN(currentSpeed)) {
            return;
        }

        float fovWithGear = ((float) (currentSpeed / walkSpeed) + 1.0F) / 2.0F;
        float fovWithoutModGear = ((float) (speedWithoutModGear / walkSpeed) + 1.0F) / 2.0F;
        if (fovWithGear > 0.001F) {
            event.setNewFovModifier(event.getNewFovModifier() * (fovWithoutModGear / fovWithGear));
        }
    }

    private static boolean isModSlowModifier(AttributeModifier mod) {
        return mod.getAmount() < 0.0 && mod.getName() != null && mod.getName().startsWith(MOD_MODIFIER_PREFIX);
    }

    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (WorkbenchCameraController.isCameraControlling() && event.usedConfiguredFov()) {
            double fov = Math.max(36.0D, event.getFOV() + WorkbenchCameraController.getFovDelta());
            event.setFOV(fov);
            return;
        }
        if (HelmetInspectController.isCameraControlling() && event.usedConfiguredFov()) {
            double fov = Math.max(38.0D, event.getFOV() + HelmetInspectController.getFovDelta());
            event.setFOV(fov);
            return;
        }
        if (ArmorInspectController.isCameraControlling() && event.usedConfiguredFov()) {
            double fov = Math.max(38.0D, event.getFOV() + ArmorInspectController.getFovDelta());
            event.setFOV(fov);
        }
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (WorkbenchCameraController.isCameraControlling()) {
            event.setRoll(event.getRoll() + WorkbenchCameraController.getCurrentRoll());
            return;
        }
        if (HelmetInspectController.isCameraControlling()) {
            HelmetInspectController.applyCameraAngles(event);
            return;
        }
        if (ArmorInspectController.isCameraControlling()) {
            ArmorInspectController.applyCameraAngles(event);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        if (NvgClientHandler.isFlippingNvg()) {
            float p = NvgClientHandler.getFlipProgress();
            boolean turningOn = NvgClientHandler.isFlipTargetOn();
            float reach = Mth.sin(p * Mth.PI);
            float snap = Mth.sin(Mth.clamp((p - 0.38F) / 0.24F, 0.0F, 1.0F) * Mth.PI);
            // 极克制的轻微点头反馈（< 0.6°），避免快速开关夜视仪时产生眩晕感
            float pitchKick = turningOn ? (0.25F * reach + 0.35F * snap) : (-0.20F * reach - 0.30F * snap);
            event.setPitch(event.getPitch() + pitchKick);
            event.setRoll(event.getRoll() + 0.25F * reach);
        }
        long elapsedFlinch = System.currentTimeMillis() - headshotFlinchStartMs;
        if (headshotFlinchStartMs > 0L && elapsedFlinch >= 0L && elapsedFlinch < HEADSHOT_FLINCH_DURATION_MS) {
            float fp = elapsedFlinch / (float) HEADSHOT_FLINCH_DURATION_MS;
            float impulse = Mth.sin(fp * Mth.PI) * (1.0F - fp * 0.35F);
            event.setPitch(event.getPitch() - headshotFlinchPitch * impulse);
            event.setRoll(event.getRoll() + headshotFlinchRoll * impulse);
        }
        float blastPitch = GrenadeAnimController.getCameraTremorPitch()
                + BlastClientEffects.getCameraShakePitch()
                + BlastClientEffects.getGasDistortionPitch();
        float blastYaw = BlastClientEffects.getCameraShakeYaw()
                + BlastClientEffects.getGasDistortionYaw();
        float blastRoll = GrenadeAnimController.getCameraTremorRoll()
                + BlastClientEffects.getCameraShakeRoll()
                + BlastClientEffects.getGasDistortionRoll();
        if (blastPitch != 0.0F) {
            event.setPitch(event.getPitch() + blastPitch);
        }
        if (blastYaw != 0.0F) {
            event.setYaw(event.getYaw() + blastYaw);
        }
        if (blastRoll != 0.0F) {
            event.setRoll(event.getRoll() + blastRoll);
        }
        if (EntrenchAnimController.isAnimatingLocalFirstPerson() && !isInsertingPlate(player)) {
            EntrenchAnimController.applyCameraMotion(event);
        }
        if (DetonatorAnimController.isAnimatingLocalFirstPerson() && !isInsertingPlate(player)) {
            DetonatorAnimController.applyCameraMotion(event);
        }
        if (!isInsertingPlate(player) || BastionClientApi.isFirstPersonPlateAnimOverridden(player)) {
            return;
        }
        float p = getInsertProgress(player, (float) event.getPartialTick());
        float envelope = Mth.sin(p * Mth.PI);
        float patBump = Mth.sin(Mth.clamp((p - 0.78F) / 0.18F, 0.0F, 1.0F) * Mth.PI);
        float dir = getActiveArmSign(player);

        // 轻微低头看胸前与侧倾，并在拍实锁定时给一个干脆的小点头回弹
        event.setPitch(event.getPitch() + 2.1F * envelope + 0.85F * patBump);
        event.setRoll(event.getRoll() - dir * 1.25F * envelope);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderHand(RenderHandEvent event) {
        if (WorkbenchCameraController.isCameraControlling()) {
            event.setCanceled(true);
            return;
        }
        if (HelmetInspectController.isCameraControlling()) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player != null && !player.isSpectator()
                    && mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer playerRenderer) {
                HelmetInspectController.renderFirstPersonOverride(event, playerRenderer, player);
            } else {
                event.setCanceled(true);
            }
            return;
        }
        if (ArmorInspectController.isCameraControlling()) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player != null && !player.isSpectator()
                    && mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer playerRenderer) {
                ArmorInspectController.renderFirstPersonOverride(event, playerRenderer, player);
            } else {
                event.setCanceled(true);
            }
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null
                || player.isSpectator()
                || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        if (NvgClientHandler.isFlippingNvg() && !isInsertingPlate(player)) {
            if (mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer playerRenderer) {
                renderNvgFlipHand(event, playerRenderer, player);
            }
            return;
        }
        if (GrenadeAnimController.isAnimatingLocalFirstPerson() && !isInsertingPlate(player)) {
            if (mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer playerRenderer) {
                GrenadeAnimController.renderFirstPersonOverride(event, playerRenderer, player);
            }
            return;
        }
        if (EntrenchAnimController.isAnimatingLocalFirstPerson() && !isInsertingPlate(player)) {
            if (mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer playerRenderer) {
                EntrenchAnimController.renderFirstPersonOverride(event, playerRenderer, player);
            }
            return;
        }
        if (DetonatorAnimController.isAnimatingLocalFirstPerson() && !isInsertingPlate(player)) {
            if (mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer playerRenderer) {
                DetonatorAnimController.renderFirstPersonOverride(event, playerRenderer, player);
            }
            return;
        }
        if (!isInsertingPlate(player)
                || BastionClientApi.isFirstPersonPlateAnimOverridden(player)) {
            return;
        }
        if (!(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer playerRenderer)) {
            return;
        }

        float p = getInsertProgress(player, event.getPartialTick());
        PoseStack poseStack = event.getPoseStack();

        // 主手（持板手）：复用与插板完全相同的空间变换，使拳头始终握住插板右上沿同步举起、下压与拍实
        if (event.getHand() == player.getUsedItemHand()) {
            HumanoidArm activeArm = (event.getHand() == InteractionHand.MAIN_HAND)
                    ? player.getMainArm()
                    : player.getMainArm().getOpposite();
            int dirSign = (activeArm == HumanoidArm.RIGHT) ? 1 : -1;

            float entry = smoothstep(0.00F, 0.24F, p);
            float pat = Mth.sin(Mth.clamp((p - 0.84F) / 0.14F, 0.0F, 1.0F) * Mth.PI);
            float fadeOut = smoothstep(0.88F, 1.00F, p);

            poseStack.pushPose();
            BastionClientExtensions.applyPlateInsertTransform(poseStack, dirSign, p);
            // 贴合插板右侧外沿握持，保持在板面外侧不穿入板心，结尾轻拍后顺势收回
            poseStack.translate(
                    dirSign * (0.38F + 0.08F * fadeOut),
                    -0.20F - 0.14F * (1.0F - entry) + 0.10F * pat - 0.14F * fadeOut,
                    0.44F - 0.05F * pat
            );
            poseStack.mulPose(Axis.XP.rotationDegrees(-46.0F * entry + 14.0F * pat + 16.0F * fadeOut));
            poseStack.mulPose(Axis.ZP.rotationDegrees(dirSign * (16.0F * entry - 8.0F * fadeOut)));
            poseStack.translate(dirSign * (5.0F / 16.0F), -2.0F / 16.0F, 0.0F);

            if (activeArm == HumanoidArm.RIGHT) {
                playerRenderer.renderRightHand(poseStack, event.getMultiBufferSource(), event.getPackedLight(), player);
            } else {
                playerRenderer.renderLeftHand(poseStack, event.getMultiBufferSource(), event.getPackedLight(), player);
            }
            poseStack.popPose();
            return;
        }

        if (!event.getItemStack().isEmpty()) {
            float lower = Mth.sin(p * Mth.PI);
            poseStack.translate(0.0F, -0.34F * lower, 0.0F);
            return;
        }

        // 副手（通常为左手）：伸向胸前扯开魔术贴翻盖 -> 撑住袋口配合塞板 -> 拍合封口后收回
        HumanoidArm offArm = (event.getHand() == InteractionHand.MAIN_HAND)
                ? player.getMainArm()
                : player.getMainArm().getOpposite();
        float offDir = (offArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;

        float entry = smoothstep(0.00F, 0.24F, p);
        float reach = smoothstep(0.04F, 0.26F, p);
        float ripFlap = smoothstep(0.24F, 0.44F, p);
        float holdOpen = Mth.sin(Mth.clamp((p - 0.28F) / 0.56F, 0.0F, 1.0F) * Mth.PI);
        float flapClose = smoothstep(0.84F, 0.96F, p);
        float fadeOut = smoothstep(0.92F, 1.00F, p);

        float sx = 0.54F - 0.02F * reach + 0.02F * holdOpen + 0.06F * fadeOut;
        float sy = -0.68F - 0.42F * (1.0F - entry) + 0.16F * reach - 0.04F * ripFlap + 0.04F * flapClose - 0.28F * fadeOut;
        float sz = -0.26F - 0.02F * reach;
        float xpDeg = -34.0F - 12.0F * reach - 16.0F * ripFlap + 14.0F * flapClose + 14.0F * fadeOut;
        float zpDeg = 18.0F + 6.0F * reach - 6.0F * ripFlap + 6.0F * flapClose - 10.0F * fadeOut;

        renderFirstPersonArm(poseStack, event, playerRenderer, player, offArm, offDir, sx, sy, sz, xpDeg, zpDeg);
        event.setCanceled(true);
    }

    private static void renderFirstPersonArm(
            PoseStack poseStack,
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player,
            HumanoidArm arm,
            float dirSign,
            float sx,
            float sy,
            float sz,
            float xpDeg,
            float zpDeg
    ) {
        poseStack.pushPose();
        poseStack.translate(dirSign * sx, sy, sz);
        poseStack.mulPose(Axis.XP.rotationDegrees(xpDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(dirSign * zpDeg));
        // 抵消 PlayerModel 手臂自身 (±5px, +2px, 0) 枢轴偏置，使肩部原点落在上方锚点
        poseStack.translate(dirSign * (5.0F / 16.0F), -2.0F / 16.0F, 0.0F);

        if (arm == HumanoidArm.RIGHT) {
            playerRenderer.renderRightHand(poseStack, event.getMultiBufferSource(), event.getPackedLight(), player);
        } else {
            playerRenderer.renderLeftHand(poseStack, event.getMultiBufferSource(), event.getPackedLight(), player);
        }
        poseStack.popPose();
    }

    private static void renderNvgFlipHand(RenderHandEvent event, PlayerRenderer playerRenderer, LocalPlayer player) {
        // 原版在副手为空时不会触发 OFF_HAND 的 RenderHandEvent，因此统一在 MAIN_HAND 渲染左手与 3D 夜视仪
        if (event.getHand() == InteractionHand.OFF_HAND) {
            event.setCanceled(true);
            return;
        }

        float p = NvgClientHandler.getFlipProgress();
        boolean turningOn = NvgClientHandler.isFlipTargetOn();
        PoseStack poseStack = event.getPoseStack();

        // 1) 在独立 pushPose 中渲染左手与 3D 夜视仪绕额头支架翻折动画
        renderNvgFlipOverlayAndArm(poseStack, event, playerRenderer, player, p, turningOn);

        // 2) 主手（含 TACZ 枪械与双手）：动画期间顺滑收起至屏幕下方，结束后再顺滑抬回，避免“3只手”
        float holster = Math.min(smoothstep(0.00F, 0.16F, p), 1.0F - smoothstep(0.80F, 1.00F, p));
        if (!event.getItemStack().isEmpty()) {
            if (holster > 0.90F) {
                event.setCanceled(true);
                return;
            }
            poseStack.translate(0.0F, -1.05F * holster, -0.15F * holster);
            poseStack.mulPose(Axis.XP.rotationDegrees(-24.0F * holster));
        } else if (holster > 0.05F) {
            event.setCanceled(true);
        }
    }

    private static void renderNvgFlipOverlayAndArm(
            PoseStack poseStack,
            RenderHandEvent event,
            PlayerRenderer playerRenderer,
            LocalPlayer player,
            float p,
            boolean turningOn
    ) {
        float handIn;
        float handOut;
        float pullT;
        if (turningOn) {
            handIn = smoothstep(0.04F, 0.22F, p);
            handOut = smoothstep(0.62F, 0.84F, p);
            pullT = smoothstep(0.18F, 0.58F, p);
        } else {
            handIn = smoothstep(0.12F, 0.28F, p);
            handOut = smoothstep(0.74F, 0.94F, p);
            pullT = 1.0F - smoothstep(0.24F, 0.72F, p);
        }

        boolean showModel = turningOn ? (p >= 0.05F && p <= 0.66F) : (p >= 0.16F && p <= 0.88F);
        if (showModel) {
            float modelT = turningOn
                    ? smoothstep(0.06F, 0.58F, p)
                    : (1.0F - smoothstep(0.18F, 0.84F, p));
            renderFirstPersonNvgModel(poseStack, event, modelT);
        }

        if (handIn > 0.01F && handOut < 0.99F) {
            HumanoidArm offArm = player.getMainArm().getOpposite();
            float dirSign = (offArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
            float visible = handIn * (1.0F - handOut);

            // 左手外移至左侧抓握镜架边缘，避免挡住屏幕中央夜视仪模型
            float sx = 0.62F - 0.08F * visible + 0.03F * pullT;
            float sy = -0.44F + 0.12F * visible - 0.08F * pullT;
            float sz = -0.10F;
            float xpDeg = -75.0F + 40.0F * visible - 26.0F * pullT;
            float zpDeg = 4.0F + 6.0F * visible;

            renderFirstPersonArm(poseStack, event, playerRenderer, player, offArm, dirSign, sx, sy, sz, xpDeg, zpDeg);
        }
    }

    private static void renderFirstPersonNvgModel(PoseStack poseStack, RenderHandEvent event, float t) {
        String nvgKey = NvgClientHandler.getActiveNvgKey();
        if (nvgKey.isEmpty()) {
            return;
        }
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(nvgKey);
        if (model == null) {
            return;
        }
        // 使用模型自身的 nvg_flip 额头铰链骨骼做翻折（72° 从屏幕顶部入画/退画 -> 0° 扣合双眼）
        BedrockBone flipBone = model.getBone("nvg_flip");
        float flipDeg = 72.0F * (1.0F - t);
        if (flipBone != null) {
            if (Math.abs(flipDeg) < 0.01F) {
                flipBone.rotation.identity();
            } else {
                flipBone.rotation.identity().rotateX((float) Math.toRadians(flipDeg));
            }
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(nvgKey);

        // 中后段保持可见轨迹不变，仅在首尾 30%（t<0.30）平滑加速抬出屏幕顶边外，避免半空突兀消失
        float exitLift = 1.0F - smoothstep(0.00F, 0.30F, t);
        float ny = 0.04F * (1.0F - t) + 0.22F * exitLift * exitLift;
        float nz = -0.36F + 0.24F * t;
        poseStack.pushPose();
        poseStack.translate(0.0F, ny, nz);
        poseStack.translate(0.0F, -2.7F / 16.0F, 4.9F / 16.0F);
        model.renderToBuffer(
                poseStack,
                event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(texture)),
                event.getPackedLight(),
                OverlayTexture.NO_OVERLAY
        );
        poseStack.popPose();
        if (flipBone != null) {
            flipBone.rotation.identity();
        }
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static boolean isInsertingPlate(Player player) {
        return player.isUsingItem() && player.getUseItem().getItem() instanceof BallisticPlateItem;
    }

    private static float getInsertProgress(Player player, float partialTick) {
        return Mth.clamp(
                1.0F - (player.getUseItemRemainingTicks() - partialTick + 1.0F)
                        / (float) BallisticPlateItem.USE_DURATION_TICKS,
                0.0F,
                1.0F
        );
    }

    private static float getActiveArmSign(Player player) {
        HumanoidArm activeArm = (player.getUsedItemHand() == net.minecraft.world.InteractionHand.MAIN_HAND)
                ? player.getMainArm()
                : player.getMainArm().getOpposite();
        return activeArm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
    }
}
