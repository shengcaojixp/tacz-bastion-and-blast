package com.taczbastion.client.blast;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.blast.DetonatorItem;
import com.taczbastion.blast.ExplosiveRaycastHelper;
import com.taczbastion.blast.OrdnanceItem;
import com.taczbastion.blast.OrdnanceSpec;
import com.taczbastion.blast.PlacedExplosiveEntity;
import com.taczbastion.blast.TripwireEntity;
import com.taczbastion.blast.TripwireKitItem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Locale;

/**
 * 二期爆破战术预览与 HUD 覆盖层：
 * 1. 世界预览（AFTER_TRANSLUCENT_BLOCKS）：
 *    - 绊雷多段折线实时预览（已落点金线 + 当前段绿/红判定线）；
 *    - 阔剑地雷放置地面扇形杀伤区预览（清晰标明“此面向敌”覆盖范围）。
 * 2. HUD 覆盖层（HOTBAR）：
 *    - 绊雷布线状态提示芯片（锚点计数、总长、当前段校验结果与潜行收尾/撤回提示）；
 *    - 手持起爆器战术状态芯片（型号、频道 CH-1..4、齐爆/单爆模式、就绪装药计数）；
 *    - 排爆钳长按拆弹实时进度条。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ExplosiveClientOverlay {
    private static int defuseTargetId = 0;
    private static int defuseProgressTicks = 0;
    private static int defuseTotalTicks = 0;
    private static String defuseLabelKey = "";
    private static long lastDefuseUpdateMs = 0L;

    private static int digTargetId = 0;
    private static int digProgressTicks = 0;
    private static int digTotalTicks = 0;
    private static boolean digUnearthing = false;
    private static String digLabelKey = "";
    private static long lastDigUpdateMs = 0L;

    private static TripwireKitItem.SegmentStatus lastPreviewStatus = TripwireKitItem.SegmentStatus.BLOCKED;
    private static double lastPreviewSegLen = 0.0D;
    private static double lastPreviewTotalLen = 0.0D;
    private static int lastPreviewNodeCount = 0;
    private static int lastPreviewAvailMeters = TripwireKitItem.MAX_WIRE_METERS;
    private static boolean lastPreviewHasTarget = false;
    private static long lastPreviewUpdateMs = 0L;

    private static int cachedDetReadyCount = 0;
    private static long cachedDetLastTick = Long.MIN_VALUE;
    private static int cachedDetChannel = -1;
    private static DetonatorItem.Style cachedDetStyle = null;
    private static String cachedDetDim = "";

    private ExplosiveClientOverlay() {
    }

    public static void clearAll() {
        clearDefuseProgress();
        clearDigProgress();
        lastDefuseUpdateMs = 0L;
        lastDigUpdateMs = 0L;
        lastPreviewStatus = TripwireKitItem.SegmentStatus.BLOCKED;
        lastPreviewSegLen = 0.0D;
        lastPreviewTotalLen = 0.0D;
        lastPreviewNodeCount = 0;
        lastPreviewAvailMeters = TripwireKitItem.MAX_WIRE_METERS;
        lastPreviewHasTarget = false;
        lastPreviewUpdateMs = 0L;
        cachedDetReadyCount = 0;
        cachedDetLastTick = Long.MIN_VALUE;
        cachedDetChannel = -1;
        cachedDetStyle = null;
        cachedDetDim = "";
    }

    public static void updateDefuseProgress(int targetEntityId, int progressTicks, int totalTicks, String labelKey) {
        defuseTargetId = targetEntityId;
        defuseProgressTicks = Math.max(0, progressTicks);
        defuseTotalTicks = Math.max(0, totalTicks);
        defuseLabelKey = labelKey == null ? "" : labelKey;
        lastDefuseUpdateMs = Util.getMillis();
    }

    public static void clearDefuseProgress() {
        defuseTargetId = 0;
        defuseProgressTicks = 0;
        defuseTotalTicks = 0;
        defuseLabelKey = "";
    }

    public static void updateDigProgress(
            int targetEntityId,
            int progressTicks,
            int totalTicks,
            boolean unearthing,
            String labelKey
    ) {
        digTargetId = targetEntityId;
        digProgressTicks = Math.max(0, progressTicks);
        digTotalTicks = Math.max(0, totalTicks);
        digUnearthing = unearthing;
        digLabelKey = labelKey == null ? "" : labelKey;
        lastDigUpdateMs = Util.getMillis();
    }

    public static void clearDigProgress() {
        digTargetId = 0;
        digProgressTicks = 0;
        digTotalTicks = 0;
        digUnearthing = false;
        digLabelKey = "";
    }

    @SubscribeEvent
    public static void onRenderWorldPreview(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.options.hideGui || mc.screen != null) {
            return;
        }

        ItemStack main = player.getMainHandItem();
        ItemStack tripwireKit = findHeldPendingTripwireKit(player);
        boolean showClaymorePreview = main.getItem() instanceof OrdnanceItem oi
                && oi.getSpec().kind() == OrdnanceSpec.OrdnanceKind.CLAYMORE;
        boolean showTripwirePreview = !showClaymorePreview && !tripwireKit.isEmpty();
        if (!showTripwirePreview && !showClaymorePreview) {
            return;
        }

        Vec3 camPos = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);

        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buf.getBuffer(ExplosiveRenderTypes.TRANSLUCENT_QUADS);

        if (showTripwirePreview) {
            renderTripwirePreview(mc, level, player, tripwireKit, poseStack, vc);
        } else {
            OrdnanceSpec spec = ((OrdnanceItem) main.getItem()).getSpec();
            renderClaymorePreview(mc, level, player, spec, poseStack, vc);
        }

        buf.endBatch(ExplosiveRenderTypes.TRANSLUCENT_QUADS);
        poseStack.popPose();
    }

    private static void renderTripwirePreview(
            Minecraft mc,
            ClientLevel level,
            LocalPlayer player,
            ItemStack stack,
            PoseStack poseStack,
            VertexConsumer vc
    ) {
        String curDim = level.dimension().location().toString();
        if (!curDim.equals(TripwireKitItem.getPendingDim(stack))) {
            lastPreviewUpdateMs = 0L;
            return;
        }
        List<Vec3> placedWirePts = TripwireKitItem.getPendingWirePoints(stack);
        if (placedWirePts.isEmpty()) {
            lastPreviewUpdateMs = 0L;
            return;
        }

        // 1. 绘制所有已确认拐点与金黄色折线段
        for (int i = 0; i < placedWirePts.size(); i++) {
            Vec3 p = placedWirePts.get(i);
            ExplosiveRenderTypes.drawGlowDot(poseStack, vc, (float) p.x, (float) p.y, (float) p.z, 0.025F, 245, 200, 65, 225);
            if (i + 1 < placedWirePts.size()) {
                ExplosiveRenderTypes.drawBeamQuad(poseStack, vc, p, placedWirePts.get(i + 1), 0.0065F, 245, 200, 65, 215);
            }
        }

        // 2. 计算当前准星目标挂线点（与服务端 100% 同源解析）
        boolean fromMine = TripwireKitItem.isPendingMineAnchor(stack);
        Vec3 aimWirePt = null;
        boolean hasTarget = false;
        if (!fromMine) {
            PlacedExplosiveEntity mine = ExplosiveRaycastHelper.findAimedExplosive(player, 5.0D);
            if (mine != null && mine.getState() == PlacedExplosiveEntity.STATE_IDLE) {
                aimWirePt = mine.getTripwireAnchorPos();
                hasTarget = true;
            }
        }
        if (aimWirePt == null) {
            if (mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
                TripwireKitItem.AnchorTarget resolved = TripwireKitItem.resolveAnchorTarget(
                        level, bhr.getBlockPos(), bhr.getDirection(), bhr.getLocation()
                );
                if (resolved != null) {
                    aimWirePt = TripwireEntity.computeWirePoint(resolved.pos(), resolved.face(), false);
                    hasTarget = true;
                } else {
                    aimWirePt = bhr.getLocation().add(0.0D, 0.14D, 0.0D);
                }
            } else {
                aimWirePt = player.getEyePosition().add(player.getLookAngle().scale(4.5D));
            }
        }

        Vec3 lastWirePt = placedWirePts.get(placedWirePts.size() - 1);
        double existingSpan = TripwireKitItem.getPendingTotalSpan(placedWirePts);
        int availMeters = player.getAbilities().instabuild
                ? TripwireKitItem.MAX_WIRE_METERS
                : TripwireKitItem.getRemainingMeters(stack);
        TripwireKitItem.SegmentStatus segStatus;
        double segLen;
        if (hasTarget) {
            TripwireKitItem.SegmentCheck check = TripwireKitItem.validateSegment(
                    level, lastWirePt, aimWirePt, existingSpan, availMeters);
            segStatus = check.status();
            segLen = check.segLen();
        } else {
            segStatus = TripwireKitItem.SegmentStatus.BLOCKED;
            segLen = lastWirePt.distanceTo(aimWirePt);
        }

        lastPreviewStatus = segStatus;
        lastPreviewSegLen = segLen;
        lastPreviewTotalLen = existingSpan;
        lastPreviewNodeCount = placedWirePts.size();
        lastPreviewAvailMeters = availMeters;
        lastPreviewHasTarget = hasTarget;
        lastPreviewUpdateMs = Util.getMillis();

        boolean valid = hasTarget && segStatus == TripwireKitItem.SegmentStatus.OK;
        int r = valid ? 60 : 235;
        int g = valid ? 235 : 55;
        int b = valid ? 120 : 55;
        ExplosiveRenderTypes.drawBeamQuad(poseStack, vc, lastWirePt, aimWirePt, 0.008F, r, g, b, 195);
        ExplosiveRenderTypes.drawGlowDot(poseStack, vc, (float) aimWirePt.x, (float) aimWirePt.y, (float) aimWirePt.z, 0.025F, r, g, b, 220);
    }

    private static void renderClaymorePreview(
            Minecraft mc,
            ClientLevel level,
            LocalPlayer player,
            OrdnanceSpec spec,
            PoseStack poseStack,
            VertexConsumer vc
    ) {
        if (!(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
            return;
        }
        if (bhr.getDirection() != Direction.UP
                || !level.getBlockState(bhr.getBlockPos()).isFaceSturdy(level, bhr.getBlockPos(), Direction.UP)) {
            return;
        }
        Vec3 origin = bhr.getLocation().add(0.0D, 0.03D, 0.0D);
        float yawRad = Mth.wrapDegrees(player.getYRot()) * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(-Mth.sin(yawRad), 0.0D, Mth.cos(yawRad));
        float previewLen = Math.min(4.2F, spec.triggerRange());
        float halfAngleRad = spec.coneHalfAngleDeg() * Mth.DEG_TO_RAD;
        int segments = 12;

        Matrix4f mat = poseStack.last().pose();
        for (int i = 0; i < segments; i++) {
            float a0 = Mth.lerp((float) i / segments, -halfAngleRad, halfAngleRad);
            float a1 = Mth.lerp((float) (i + 1) / segments, -halfAngleRad, halfAngleRad);
            Vec3 p0 = origin.add(rotateY(fwd, a0).scale(previewLen));
            Vec3 p1 = origin.add(rotateY(fwd, a1).scale(previewLen));
            // 用退化四边形模拟地面扇区填充
            ExplosiveRenderTypes.emitQuad(mat, vc, origin, p0, p1, origin, 235, 60, 45, 55);
        }
        ExplosiveRenderTypes.drawBeamQuad(
                poseStack, vc,
                origin.add(0.0D, 0.18D, 0.0D),
                origin.add(0.0D, 0.18D, 0.0D).add(fwd.scale(previewLen)),
                0.008F, 255, 85, 70, 175
        );
    }

    private static Vec3 rotateY(Vec3 v, float rad) {
        float cos = Mth.cos(rad);
        float sin = Mth.sin(rad);
        return new Vec3(v.x * cos - v.z * sin, v.y, v.x * sin + v.z * cos);
    }

    @SubscribeEvent
    public static void onRenderHud(RenderGuiOverlayEvent.Post event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id())) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.options.hideGui || mc.screen != null) {
            return;
        }

        GuiGraphics gui = event.getGuiGraphics();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        ItemStack detStack = findHeldDetonator(player);
        if (!detStack.isEmpty() && detStack.getItem() instanceof DetonatorItem det) {
            renderDetonatorChip(mc, level, player, gui, sw, sh, detStack, det);
        }

        ItemStack tripwireKit = findHeldPendingTripwireKit(player);
        if (!tripwireKit.isEmpty() && Util.getMillis() - lastPreviewUpdateMs <= 350L) {
            renderTripwireChip(mc, gui, sw, sh, !detStack.isEmpty());
        }

        if (defuseTotalTicks > 0 && Util.getMillis() - lastDefuseUpdateMs <= 450L) {
            renderDefuseBar(mc, gui, sw, sh);
        } else if (defuseTotalTicks > 0 && Util.getMillis() - lastDefuseUpdateMs > 450L) {
            clearDefuseProgress();
        }

        if (digTotalTicks > 0 && Util.getMillis() - lastDigUpdateMs <= 450L) {
            renderDigBar(mc, gui, sw, sh);
        } else if (digTotalTicks > 0 && Util.getMillis() - lastDigUpdateMs > 450L) {
            clearDigProgress();
        }
    }

    private static ItemStack findHeldPendingTripwireKit(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof TripwireKitItem && TripwireKitItem.hasPendingAnchor(main)) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof TripwireKitItem && TripwireKitItem.hasPendingAnchor(off)) {
            return off;
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack findHeldDetonator(LocalPlayer player) {
        if (player.getMainHandItem().getItem() instanceof DetonatorItem) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().getItem() instanceof DetonatorItem) {
            return player.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }

    private static void renderDetonatorChip(
            Minecraft mc,
            ClientLevel level,
            LocalPlayer player,
            GuiGraphics gui,
            int sw,
            int sh,
            ItemStack stack,
            DetonatorItem det
    ) {
        int ch = DetonatorItem.getChannel(stack);
        boolean salvo = DetonatorItem.isSalvoMode(stack);
        DetonatorItem.Style style = det.getStyle();
        long gameTime = level.getGameTime();
        String dimId = level.dimension().location().toString();
        if (cachedDetLastTick == Long.MIN_VALUE
                || gameTime < cachedDetLastTick
                || (gameTime - cachedDetLastTick) >= 5L
                || ch != cachedDetChannel
                || style != cachedDetStyle
                || !dimId.equals(cachedDetDim)) {
            double rangeSq = style.range() * style.range();
            int count = 0;
            for (Entity e : level.entitiesForRendering()) {
                if (e instanceof PlacedExplosiveEntity exp
                        && exp.isAlive()
                        && exp.isRemoteDetonatable()
                        && exp.isOwnedBy(player)
                        && exp.getChannel() == ch
                        && exp.getState() == PlacedExplosiveEntity.STATE_IDLE
                        && exp.distanceToSqr(player) <= rangeSq) {
                    count++;
                }
            }
            cachedDetReadyCount = count;
            cachedDetLastTick = gameTime;
            cachedDetChannel = ch;
            cachedDetStyle = style;
            cachedDetDim = dimId;
        }
        int readyCount = cachedDetReadyCount;

        String tag = det.getStyle() == DetonatorItem.Style.M57_CLACKER ? "M57" : "PM-4";
        Component modeText = Component.translatable(salvo
                ? "hud.tacz_bnb.ordnance.mode_salvo"
                : "hud.tacz_bnb.ordnance.mode_single");
        Component readyText = Component.translatable("hud.tacz_bnb.ordnance.armed_count", readyCount);

        int leftContentW = 7 + mc.font.width(tag) + 6 + (4 * 13) + 5 + mc.font.width(modeText);
        int rightW = mc.font.width(readyText);
        int boxW = Math.max(196, leftContentW + rightW + 16);
        int boxH = 18;
        int x0 = (sw - boxW) / 2;
        int y0 = sh - 60;

        gui.fill(x0, y0, x0 + boxW, y0 + boxH, 0xB8101418);
        gui.fill(x0, y0, x0 + 2, y0 + boxH, readyCount > 0 ? 0xFFF59E0B : 0xFF525866);
        gui.fill(x0, y0, x0 + boxW, y0 + 1, 0x40FFFFFF);
        gui.fill(x0, y0 + boxH - 1, x0 + boxW, y0 + boxH, 0x55000000);

        int cx = x0 + 7;
        int cy = y0 + 5;
        gui.drawString(mc.font, tag, cx, cy, 0xFFD1D5DB, false);
        cx += mc.font.width(tag) + 6;

        for (int i = 1; i <= 4; i++) {
            boolean active = (i == ch);
            int pipBg = active ? 0xFFF59E0B : 0xFF262B33;
            int pipFg = active ? 0xFF111317 : 0xFF8B949E;
            gui.fill(cx, y0 + 3, cx + 11, y0 + 15, pipBg);
            gui.drawString(mc.font, Integer.toString(i), cx + 3, cy, pipFg, false);
            cx += 13;
        }

        cx += 5;
        gui.drawString(mc.font, modeText, cx, cy, salvo ? 0xFF38BDF8 : 0xFFFBBF24, false);
        gui.drawString(mc.font, readyText, x0 + boxW - rightW - 6, cy, readyCount > 0 ? 0xFF4ADE80 : 0xFF9CA3AF, false);
    }

    private static void renderTripwireChip(Minecraft mc, GuiGraphics gui, int sw, int sh, boolean hasDetonatorChip) {
        boolean ok = lastPreviewHasTarget && lastPreviewStatus == TripwireKitItem.SegmentStatus.OK;
        Component statusComp;
        int statusColor;
        if (!lastPreviewHasTarget) {
            statusComp = Component.translatable("hud.tacz_bnb.tripwire.status_no_surface");
            statusColor = 0xFFF87171;
        } else {
            int neededMeters = Math.max(1, (int) Math.ceil(Math.max(0.0D, lastPreviewTotalLen + lastPreviewSegLen)));
            statusComp = switch (lastPreviewStatus) {
                case OK -> Component.translatable("hud.tacz_bnb.tripwire.status_ok",
                        String.format(Locale.ROOT, "%.1f", lastPreviewSegLen));
                case TOO_SHORT -> Component.translatable("hud.tacz_bnb.tripwire.status_too_short");
                case TOO_LONG -> Component.translatable("hud.tacz_bnb.tripwire.status_too_long",
                        String.format(Locale.ROOT, "%.1f", lastPreviewSegLen));
                case TOTAL_TOO_LONG -> Component.translatable("hud.tacz_bnb.tripwire.status_total_too_long");
                case INSUFFICIENT_WIRE -> Component.translatable("hud.tacz_bnb.tripwire.status_no_wire")
                        .append(Component.literal(String.format(Locale.ROOT, " (%d/%dm)", neededMeters, lastPreviewAvailMeters)));
                case BLOCKED -> Component.translatable("hud.tacz_bnb.tripwire.status_blocked");
            };
            statusColor = ok ? 0xFF4ADE80 : 0xFFF87171;
        }

        double maxSpanShown = Math.min(TripwireKitItem.MAX_TOTAL_SPAN_METERS, lastPreviewAvailMeters);
        Component headerComp = Component.translatable(
                "hud.tacz_bnb.tripwire.header",
                lastPreviewNodeCount,
                TripwireKitItem.MAX_NODES,
                String.format(Locale.ROOT, "%.1f", lastPreviewTotalLen),
                String.format(Locale.ROOT, "%.0f", maxSpanShown)
        );
        Component controlsComp = Component.translatable(
                lastPreviewNodeCount >= 2
                        ? "hud.tacz_bnb.tripwire.controls_finish"
                        : "hud.tacz_bnb.tripwire.controls_cancel"
        );

        int row1W = mc.font.width(headerComp) + 10 + mc.font.width(statusComp);
        int row2W = mc.font.width(controlsComp);
        int boxW = Math.max(198, Math.max(row1W, row2W) + 14);
        int boxH = 26;
        int x0 = (sw - boxW) / 2;
        int y0 = hasDetonatorChip ? (sh - 90) : (sh - 66);

        gui.fill(x0, y0, x0 + boxW, y0 + boxH, 0xBE101418);
        gui.fill(x0, y0, x0 + 2, y0 + boxH, ok ? 0xFF4ADE80 : 0xFFF59E0B);
        gui.fill(x0, y0, x0 + boxW, y0 + 1, 0x38FFFFFF);
        gui.fill(x0, y0 + boxH - 1, x0 + boxW, y0 + boxH, 0x55000000);

        gui.drawString(mc.font, headerComp, x0 + 7, y0 + 4, 0xFFFBBF24, false);
        gui.drawString(mc.font, statusComp, x0 + boxW - mc.font.width(statusComp) - 6, y0 + 4, statusColor, false);
        gui.drawString(mc.font, controlsComp, x0 + 7, y0 + 15, 0xFF9CA3AF, false);
    }

    private static void renderDefuseBar(Minecraft mc, GuiGraphics gui, int sw, int sh) {
        renderActionProgressBar(
                mc, gui, sw, sh,
                defuseProgressTicks, defuseTotalTicks, defuseLabelKey,
                "item.tacz_bnb.tool_defuse_pliers",
                "hud.tacz_bnb.ordnance.defusing",
                0xFF67E8F9, 0xFF22D3EE
        );
    }

    private static void renderDigBar(Minecraft mc, GuiGraphics gui, int sw, int sh) {
        String key = digUnearthing
                ? "hud.tacz_bnb.ordnance.unearthing"
                : "hud.tacz_bnb.ordnance.burying";
        renderActionProgressBar(
                mc, gui, sw, sh,
                digProgressTicks, digTotalTicks, digLabelKey,
                "item.tacz_bnb.tool_etool_us_m1967",
                key,
                digUnearthing ? 0xFFFDE68A : 0xFFFBBF24,
                digUnearthing ? 0xFFF59E0B : 0xFFD97706
        );
    }

    private static void renderActionProgressBar(
            Minecraft mc,
            GuiGraphics gui,
            int sw,
            int sh,
            int progressTicks,
            int totalTicks,
            String labelKey,
            String fallbackKey,
            String formatKey,
            int textColor,
            int barColor
    ) {
        float ratio = Mth.clamp((float) progressTicks / Math.max(1, totalTicks), 0.0F, 1.0F);
        int pct = Math.round(ratio * 100.0F);
        Component targetName = labelKey.isEmpty()
                ? Component.translatable(fallbackKey)
                : Component.translatable(labelKey);
        Component line = Component.translatable(formatKey, targetName, pct);

        int textW = mc.font.width(line);
        int barW = Math.max(148, textW + 10);
        int x0 = (sw - barW) / 2;
        int y0 = sh / 2 + 22;
        gui.fill(x0 - 4, y0 - 12, x0 + barW + 4, y0 + 9, 0xBA0E1216);
        gui.drawCenteredString(mc.font, line, sw / 2, y0 - 9, textColor);
        gui.fill(x0, y0 + 1, x0 + barW, y0 + 5, 0xFF262C36);
        int fillW = Math.round(barW * ratio);
        if (fillW > 0) {
            gui.fill(x0, y0 + 1, x0 + fillW, y0 + 5, barColor);
        }
    }
}
