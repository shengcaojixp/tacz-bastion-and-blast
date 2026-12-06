package com.taczbastion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * MOHOC 战术头盔摄像机 HUD：
 * 1) 右上角军用 Helmet-Cam 录制状态叠层（● REC 闪烁、时间码、方位角、坐标、电量与交火事件标记）；
 * 2) 准星下方轻量光学测距仪（128 格内生物/方块精确距离读数）。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class HelmetCamHudOverlay {
    private static final double RANGEFINDER_MAX_DIST = 128.0D;
    private static final String[] CARDINALS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
    private static final Style HUD_FONT_STYLE = Style.EMPTY.withFont(
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "tactical"));

    private static Component hudText(String s) {
        return Component.literal(s).withStyle(HUD_FONT_STYLE);
    }

    private static long recStartMs = -1L;
    private static long eventMarkUntilMs = 0L;
    private static int lastHurtTime = 0;
    private static String cachedRangeText = null;
    private static int cachedRangeColor = 0x8894A3B8;
    private static boolean cachedRangeAux = false;
    private static long nextRangeUpdateMs = 0L;

    private HelmetCamHudOverlay() {
    }

    public static void markCombatEvent() {
        eventMarkUntilMs = System.currentTimeMillis() + 2600L;
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        recStartMs = -1L;
        eventMarkUntilMs = 0L;
        lastHurtTime = 0;
        cachedRangeText = null;
        cachedRangeColor = 0x8894A3B8;
        cachedRangeAux = false;
        nextRangeUpdateMs = 0L;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            recStartMs = -1L;
            eventMarkUntilMs = 0L;
            lastHurtTime = 0;
            cachedRangeText = null;
            cachedRangeColor = 0x8894A3B8;
            cachedRangeAux = false;
            nextRangeUpdateMs = 0L;
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) {
            lastHurtTime = 0;
            recStartMs = -1L;
            return;
        }
        if (player.hurtTime > lastHurtTime) {
            markCombatEvent();
        }
        lastHurtTime = player.hurtTime;
    }

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && event.getEntity() == mc.player) {
            markCombatEvent();
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && event.getSource().getEntity() == mc.player) {
            markCombatEvent();
        }
    }

    @SubscribeEvent
    public static void onRenderGuiOverlayPost(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || !mc.options.getCameraType().isFirstPerson() || mc.options.hideGui) {
            recStartMs = -1L;
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem) || !HelmetStorage.isCameraPowered(helmet)) {
            recStartMs = -1L;
            return;
        }

        long now = System.currentTimeMillis();
        if (recStartMs < 0L) {
            recStartMs = now;
        }

        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        renderBodycamBox(g, font, player, helmet, screenW, now);
        renderRangefinder(g, font, mc, player, helmet, screenW, screenH);
    }

    private static void renderBodycamBox(
            GuiGraphics g,
            Font font,
            Player player,
            ItemStack helmet,
            int screenW,
            long now
    ) {
        long elapsed = Math.max(0L, now - recStartMs);
        long totalSec = elapsed / 1000L;
        int hrs = (int) (totalSec / 3600L) % 100;
        int mins = (int) ((totalSec / 60L) % 60L);
        int secs = (int) (totalSec % 60L);
        int frames = (int) ((elapsed % 1000L) * 60L / 1000L);

        float yaw = Mth.wrapDegrees(player.getYRot());
        float heading = (yaw + 360.0F) % 360.0F;
        String cardinal = CARDINALS[Math.round(heading / 45.0F) % 8];
        int deg = Math.round(((yaw + 180.0F) % 360.0F + 360.0F) % 360.0F);

        int camSlot = HelmetStorage.getCameraSlot(helmet);
        boolean auxBoost = HelmetStorage.isAuxPowerActive(helmet);
        ItemStack powerStack = auxBoost
                ? HelmetStorage.getModule(helmet, HelmetStorage.SLOT_COUNTERWEIGHT)
                : (camSlot >= 0 ? HelmetStorage.getModule(helmet, camSlot) : ItemStack.EMPTY);
        int batPct = powerStack.isEmpty() ? 100 : HelmetStorage.getBatteryPercent(powerStack);

        boolean blink = ((now / 500L) & 1L) == 0L;
        boolean eventActive = now < eventMarkUntilMs;

        String camKey = "";
        if (camSlot >= 0) {
            ItemStack camStack = HelmetStorage.getModule(helmet, camSlot);
            if (camStack.getItem() instanceof com.taczbastion.item.HelmetModuleItem hmi) {
                camKey = hmi.getModelKey();
            }
        }
        String recLabel = "REC";
        String modelLabel = switch (camKey) {
            case "helmet_mod_cam_cn_dsj" -> "DSJ-T1 // 60FPS";
            case "helmet_mod_cam_strelets" -> "STRELETS // 60FPS";
            default -> "MOHOC-HD // 60FPS";
        };
        String line2 = String.format("%02d:%02d:%02d:%02d  %s %d%%",
                hrs, mins, secs, frames, auxBoost ? "AUX" : "BAT", batPct);
        String line3 = String.format("%s %03d°  %d, %d, %d",
                cardinal, deg, Mth.floor(player.getX()), Mth.floor(player.getY()), Mth.floor(player.getZ()));
        String line4 = "◆ EVENT MARKED";

        Component recComp = hudText(recLabel);
        Component modelComp = hudText(modelLabel);
        Component comp2 = hudText(line2);
        Component comp3 = hudText(line3);
        Component comp4 = hudText(line4);

        int recW = font.width(recComp);
        int modelW = font.width(modelComp);
        int w2 = font.width(comp2);
        int w3 = font.width(comp3);
        int w4 = font.width(comp4);

        int rightEdge = screenW - 15;
        int topY = 10;
        int lineStep = 10;
        int totalH = (eventActive ? 4 : 3) * lineStep - 2;

        // 右侧竖向状态条（整条统一红/暗灰同步脉冲，不再留半截红头）
        int barCol = eventActive ? 0xFFFBBF24 : (blink ? 0xFFEF4444 : 0x55334155);
        g.fill(screenW - 11, topY, screenW - 9, topY + totalH, barCol);

        g.drawString(font, recComp, rightEdge - modelW - 6 - recW, topY, blink ? 0xFFF87171 : 0xFFDC2626, true);
        g.drawString(font, modelComp, rightEdge - modelW, topY, 0xFFF1F5F9, true);

        int batColor = batPct <= 20 ? 0xFFF59E0B : (auxBoost ? 0xFF38BDF8 : 0xFFCBD5E1);
        g.drawString(font, comp2, rightEdge - w2, topY + lineStep, batColor, true);
        g.drawString(font, comp3, rightEdge - w3, topY + lineStep * 2, 0xFFB0C4DE, true);
        if (eventActive) {
            g.drawString(font, comp4, rightEdge - w4, topY + lineStep * 3, 0xFFFBBF24, true);
        }
    }

    private static void renderRangefinder(
            GuiGraphics g,
            Font font,
            Minecraft mc,
            Player player,
            ItemStack helmet,
            int screenW,
            int screenH
    ) {
        boolean auxBoost = HelmetStorage.isAuxPowerActive(helmet);
        long nowMs = System.currentTimeMillis();
        if (cachedRangeText == null || cachedRangeAux != auxBoost || nowMs >= nextRangeUpdateMs) {
            double maxDist = auxBoost ? 256.0D : RANGEFINDER_MAX_DIST;
            Vec3 eye = player.getEyePosition(mc.getFrameTime());
            Vec3 look = player.getViewVector(mc.getFrameTime());
            Vec3 end = eye.add(look.scale(maxDist));

            BlockHitResult blockHit = mc.level.clip(new ClipContext(
                    eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            double maxDistSq = maxDist * maxDist;
            Vec3 entityEnd = end;
            if (blockHit.getType() != HitResult.Type.MISS) {
                maxDistSq = blockHit.getLocation().distanceToSqr(eye);
                entityEnd = blockHit.getLocation();
            }

            AABB searchBox = player.getBoundingBox().expandTowards(look.scale(maxDist)).inflate(1.0D);
            EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                    mc.level,
                    player,
                    eye,
                    entityEnd,
                    searchBox,
                    e -> !e.isSpectator() && e.isPickable() && e != player,
                    0.0F
            );

            String sampledText;
            int sampledColor;
            if (entityHit != null && entityHit.getLocation().distanceToSqr(eye) <= maxDistSq) {
                double dist = Math.sqrt(entityHit.getLocation().distanceToSqr(eye));
                Entity target = entityHit.getEntity();
                String tag = target instanceof LivingEntity ? "BIO" : "ENT";
                if (auxBoost) {
                    double dy = entityHit.getLocation().y - eye.y;
                    sampledText = String.format("TGT %.1fm [%s] %+.1fm", dist, tag, dy);
                } else {
                    sampledText = String.format("TGT %.1fm [%s]", dist, tag);
                }
                sampledColor = 0xDDF59E0B;
            } else if (blockHit.getType() != HitResult.Type.MISS) {
                double dist = Math.sqrt(maxDistSq);
                if (auxBoost) {
                    double dy = blockHit.getLocation().y - eye.y;
                    sampledText = String.format("RNG %.1fm %+.1fm", dist, dy);
                } else {
                    sampledText = String.format("RNG %.1fm", dist);
                }
                sampledColor = auxBoost ? 0xDD38BDF8 : 0xCCBAE6FD;
            } else {
                sampledText = auxBoost ? "RNG --- [256m]" : "RNG ---";
                sampledColor = 0x8894A3B8;
            }
            cachedRangeText = sampledText;
            cachedRangeColor = sampledColor;
            cachedRangeAux = auxBoost;
            nextRangeUpdateMs = nowMs + 80L;
        }

        String text = cachedRangeText;
        int color = cachedRangeColor;

        Component comp = hudText(text);
        int textW = font.width(comp);
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(Math.round(screenW * 0.5F - textW * 0.5F), Math.round(screenH * 0.5F + 16.0F), 0.0F);
        g.drawString(font, comp, 0, 0, color, true);
        pose.popPose();
    }
}
