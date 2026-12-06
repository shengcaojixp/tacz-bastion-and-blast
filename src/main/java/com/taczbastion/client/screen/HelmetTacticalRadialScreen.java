package com.taczbastion.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.taczbastion.client.NvgClientHandler;
import com.taczbastion.client.renderer.HelmetModuleRenderer;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.List;

/**
 * 长按 N 呼出的头盔战术模块轮盘界面：
 * 供玩家在同一按键下快速切换已装配的夜视仪（NVG）、导轨战术灯（Task Light）等功能，松开按键或左键点击扇区即可切换。
 */
public class HelmetTacticalRadialScreen extends BaseTacticalRadialScreen {
    public enum ModuleAction {
        NVG,
        TASK_LIGHT_LEFT,
        TASK_LIGHT_RIGHT,
        IR_STROBE,
        HEADSET,
        GOGGLES,
        VISOR,
        COUNTERWEIGHT,
        CAMERA
    }

    public record HelmetOption(ModuleAction action, ItemStack icon, Component label, boolean active, int accentRgb, int lightMode) {
    }

    private static final float INNER_RADIUS = 32.0F;
    private static final float OUTER_RADIUS = 92.0F;
    private static final float SUB_INNER_RADIUS = OUTER_RADIUS + 6.0F;
    private static final float SUB_OUTER_RADIUS = OUTER_RADIUS + 28.0F;
    private static final float DEADZONE_RADIUS = 22.0F;

    private final List<HelmetOption> options;
    private final InputConstants.Key triggerKey;
    private int hoveredIndex = -1;
    private int subMenuIndex = -1;
    private int hoveredSubMode = -1;
    private boolean clickedInside = false;
    private boolean releasedOnce = false;

    public HelmetTacticalRadialScreen(List<HelmetOption> options, InputConstants.Key triggerKey) {
        super(Component.translatable("gui.tacz_bnb.helmet_radial.title"));
        this.options = options;
        this.triggerKey = triggerKey;
    }

    @Override
    public void tick() {
        super.tick();
        Minecraft mc = this.minecraft;
        if (mc == null || mc.player == null) {
            onClose();
            return;
        }
        if (triggerKey.getType() == InputConstants.Type.KEYSYM
                && !InputConstants.isKeyDown(mc.getWindow().getWindow(), triggerKey.getValue())) {
            if (!releasedOnce) {
                releasedOnce = true;
                confirmSelectionOrClose();
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            updateHover(mouseX, mouseY);
            if (applyCurrentHover(false)) {
                clickedInside = true;
            }
            return true;
        }
        if (button == 1) {
            TacticalUiSounds.playRadialClose();
            onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void confirmSelectionOrClose() {
        if (!clickedInside) {
            TacticalUiSounds.playRadialClose();
        }
        onClose();
    }

    private boolean applyCurrentHover(boolean closeAfter) {
        Minecraft mc = this.minecraft;
        if (mc == null || mc.player == null) {
            if (closeAfter) {
                onClose();
            }
            return false;
        }
        if (subMenuIndex >= 0 && subMenuIndex < options.size() && hoveredSubMode >= 0) {
            HelmetOption opt = options.get(subMenuIndex);
            ItemStack helmet = getEquippedHelmet();
            if (opt.action() == ModuleAction.IR_STROBE) {
                NvgClientHandler.setIrStrobeMode(mc.player, hoveredSubMode);
                if (!helmet.isEmpty() && HelmetStorage.hasIrStrobe(helmet)) {
                    HelmetStorage.setIrStrobeMode(helmet, hoveredSubMode);
                }
            } else if (opt.action() == ModuleAction.COUNTERWEIGHT) {
                NvgClientHandler.setCounterweightMode(mc.player, hoveredSubMode);
                if (!helmet.isEmpty() && HelmetStorage.hasCounterweight(helmet)) {
                    HelmetStorage.setCounterweightMode(helmet, hoveredSubMode);
                }
            } else {
                boolean isRight = opt.action() == ModuleAction.TASK_LIGHT_RIGHT;
                boolean hasLight = isRight ? HelmetStorage.hasRightTaskLight(helmet) : HelmetStorage.hasLeftTaskLight(helmet);
                NvgClientHandler.setRailTaskLightMode(mc.player, isRight, hoveredSubMode);
                if (!helmet.isEmpty() && hasLight) {
                    HelmetStorage.setRailTaskLightMode(helmet, isRight, hoveredSubMode);
                    HelmetStorage.setRailTaskLightActive(helmet, isRight, true);
                }
            }
            refreshOptionsFromHelmet(mc.player);
            if (closeAfter) {
                onClose();
            }
            return true;
        }
        if (hoveredIndex >= 0 && hoveredIndex < options.size()) {
            HelmetOption opt = options.get(hoveredIndex);
            ItemStack helmet = getEquippedHelmet();
            if (opt.action() == ModuleAction.NVG) {
                if (NvgClientHandler.triggerNvgToggle(mc.player) && !helmet.isEmpty() && HelmetStorage.getEquippedNvgKey(helmet) != null) {
                    HelmetStorage.setNvgActive(helmet, !HelmetStorage.isNvgActive(helmet));
                }
            } else if (opt.action() == ModuleAction.TASK_LIGHT_LEFT) {
                NvgClientHandler.triggerRailTaskLightToggle(mc.player, false);
                if (!helmet.isEmpty() && HelmetStorage.hasLeftTaskLight(helmet)) {
                    HelmetStorage.setRailTaskLightActive(helmet, false, !HelmetStorage.isRailTaskLightActive(helmet, false));
                }
            } else if (opt.action() == ModuleAction.TASK_LIGHT_RIGHT) {
                NvgClientHandler.triggerRailTaskLightToggle(mc.player, true);
                if (!helmet.isEmpty() && HelmetStorage.hasRightTaskLight(helmet)) {
                    HelmetStorage.setRailTaskLightActive(helmet, true, !HelmetStorage.isRailTaskLightActive(helmet, true));
                }
            } else if (opt.action() == ModuleAction.IR_STROBE) {
                NvgClientHandler.triggerIrStrobeToggle(mc.player);
                if (!helmet.isEmpty() && HelmetStorage.hasIrStrobe(helmet)) {
                    int next = HelmetStorage.isIrStrobeActive(helmet)
                            ? HelmetStorage.IR_STROBE_MODE_OFF
                            : HelmetStorage.getPreferredIrStrobeMode(helmet);
                    HelmetStorage.setIrStrobeMode(helmet, next);
                }
            } else if (opt.action() == ModuleAction.HEADSET) {
                NvgClientHandler.triggerHeadsetToggle(mc.player);
                if (!helmet.isEmpty() && HelmetStorage.hasHeadset(helmet)) {
                    HelmetStorage.setHeadsetActive(helmet, !HelmetStorage.isHeadsetActive(helmet));
                }
            } else if (opt.action() == ModuleAction.GOGGLES) {
                NvgClientHandler.triggerGogglesToggle(mc.player);
                if (!helmet.isEmpty() && HelmetStorage.hasGoggles(helmet)) {
                    HelmetStorage.setGogglesDown(helmet, !HelmetStorage.isGogglesDown(helmet));
                }
            } else if (opt.action() == ModuleAction.VISOR) {
                NvgClientHandler.triggerVisorToggle(mc.player);
                if (!helmet.isEmpty() && HelmetStorage.hasVisor(helmet)) {
                    HelmetStorage.setVisorDown(helmet, !HelmetStorage.isVisorDown(helmet));
                }
            } else if (opt.action() == ModuleAction.COUNTERWEIGHT) {
                NvgClientHandler.triggerCounterweightToggle(mc.player);
                if (!helmet.isEmpty() && HelmetStorage.hasCounterweight(helmet)) {
                    int cur = HelmetStorage.getCounterweightMode(helmet);
                    int next = cur == HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF
                            ? HelmetStorage.getPreferredCounterweightMode(helmet)
                            : HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF;
                    HelmetStorage.setCounterweightMode(helmet, next);
                }
            } else if (opt.action() == ModuleAction.CAMERA) {
                NvgClientHandler.triggerCameraToggle(mc.player);
                if (!helmet.isEmpty() && HelmetStorage.getCameraSlot(helmet) >= 0) {
                    HelmetStorage.setCameraActive(helmet, !HelmetStorage.isCameraActive(helmet));
                }
            }
            refreshOptionsFromHelmet(mc.player);
            if (closeAfter) {
                onClose();
            }
            return true;
        }
        if (closeAfter) {
            onClose();
        }
        return false;
    }

    private void refreshOptionsFromHelmet(net.minecraft.world.entity.player.Player player) {
        if (player == null) {
            return;
        }
        List<HelmetOption> fresh = NvgClientHandler.collectRadialOptions(player);
        this.options.clear();
        this.options.addAll(fresh);
        if (this.options.isEmpty()) {
            hoveredIndex = -1;
            subMenuIndex = -1;
            hoveredSubMode = -1;
            onClose();
            return;
        }
        if (hoveredIndex >= this.options.size()) {
            hoveredIndex = -1;
        }
        if (subMenuIndex >= this.options.size()) {
            subMenuIndex = -1;
            hoveredSubMode = -1;
        }
    }

    private ItemStack getEquippedHelmet() {
        Minecraft mc = this.minecraft;
        return (mc == null || mc.player == null) ? ItemStack.EMPTY : ArmorSlotHelper.getEquippedHelmet(mc.player);
    }

    private boolean isElectronicsUsable() {
        ItemStack helmet = getEquippedHelmet();
        return helmet.isEmpty() || HelmetStorage.areElectronicsUsable(helmet);
    }

    private int slotForAction(ModuleAction action) {
        return switch (action) {
            case NVG -> HelmetStorage.SLOT_NVG;
            case TASK_LIGHT_LEFT -> HelmetStorage.SLOT_LEFT_RAIL;
            case TASK_LIGHT_RIGHT -> HelmetStorage.SLOT_RIGHT_RAIL;
            case IR_STROBE -> HelmetStorage.SLOT_TOP_STROBE;
            case HEADSET -> HelmetStorage.SLOT_HEADSET;
            case COUNTERWEIGHT -> HelmetStorage.SLOT_COUNTERWEIGHT;
            case VISOR -> HelmetStorage.SLOT_VISOR;
            case CAMERA -> {
                ItemStack helmet = getEquippedHelmet();
                int camSlot = HelmetStorage.getCameraSlot(helmet);
                yield camSlot >= 0 ? camSlot : HelmetStorage.SLOT_LEFT_RAIL;
            }
            default -> HelmetStorage.SLOT_NVG;
        };
    }

    private Component resolveOptionStateText(HelmetOption opt, boolean electronicsUsable) {
        if (opt.action() == ModuleAction.GOGGLES || opt.action() == ModuleAction.VISOR) {
            return Component.translatable(opt.active()
                    ? "gui.tacz_bnb.helmet_radial.goggles_down"
                    : "gui.tacz_bnb.helmet_radial.goggles_up");
        }
        if (!electronicsUsable) {
            if (opt.action() == ModuleAction.NVG) {
                return Component.translatable(opt.active()
                        ? "gui.tacz_bnb.helmet_radial.nvg_unpowered_down"
                        : "gui.tacz_bnb.helmet_radial.nvg_unpowered_up");
            }
            return Component.translatable("gui.tacz_bnb.helmet_radial.offline");
        }
        ItemStack helmet = getEquippedHelmet();
        int slot = slotForAction(opt.action());
        ItemStack modStack = helmet.isEmpty() ? ItemStack.EMPTY : HelmetStorage.getModule(helmet, slot);
        int pct = modStack.isEmpty() ? 100 : HelmetStorage.getBatteryPercent(modStack);

        if (opt.action() == ModuleAction.COUNTERWEIGHT) {
            if (opt.lightMode() == -2) {
                return Component.translatable("gui.tacz_bnb.helmet_radial.cw_passive");
            }
            if (pct <= 0) {
                return Component.translatable("gui.tacz_bnb.helmet_radial.no_power");
            }
            String key = opt.lightMode() == HelmetStorage.COUNTERWEIGHT_MODE_BOOST ? "gui.tacz_bnb.helmet_radial.cw_boost_pct"
                    : (opt.lightMode() == HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED
                            ? "gui.tacz_bnb.helmet_radial.cw_isolated_pct"
                            : "gui.tacz_bnb.helmet_radial.cw_cutoff_pct");
            return Component.translatable(key, pct);
        }

        boolean powered = helmet.isEmpty() || HelmetStorage.isModulePowered(helmet, slot);
        if (!powered) {
            if (opt.action() == ModuleAction.NVG) {
                return Component.translatable(opt.active()
                        ? "gui.tacz_bnb.helmet_radial.nvg_no_power_down"
                        : "gui.tacz_bnb.helmet_radial.nvg_no_power_up");
            }
            return Component.translatable("gui.tacz_bnb.helmet_radial.no_power");
        }
        if (opt.action() == ModuleAction.CAMERA) {
            return Component.translatable(opt.active()
                    ? "gui.tacz_bnb.helmet_radial.camera_rec"
                    : "gui.tacz_bnb.helmet_radial.camera_standby");
        }
        return Component.translatable(opt.active()
                ? "gui.tacz_bnb.helmet_radial.on"
                : "gui.tacz_bnb.helmet_radial.off");
    }

    private int resolveOptionStateRgb(HelmetOption opt, boolean electronicsUsable) {
        if (opt.action() == ModuleAction.GOGGLES || opt.action() == ModuleAction.VISOR) {
            return opt.active() ? 0x4ADE80 : 0x94A3B8;
        }
        if (!electronicsUsable) {
            return opt.action() == ModuleAction.NVG ? 0xF59E0B : 0xF87171;
        }
        ItemStack helmet = getEquippedHelmet();
        int slot = slotForAction(opt.action());
        if (opt.action() == ModuleAction.COUNTERWEIGHT) {
            if (opt.lightMode() == -2) {
                return 0x94A3B8;
            }
            return opt.lightMode() == HelmetStorage.COUNTERWEIGHT_MODE_BOOST ? 0x22D3EE
                    : (opt.lightMode() == HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED ? 0xFBBF24 : 0xF87171);
        }
        if (!helmet.isEmpty() && !HelmetStorage.isModulePowered(helmet, slot)) {
            return opt.action() == ModuleAction.NVG ? 0xF59E0B : 0xF87171;
        }
        return opt.active() ? 0x4ADE80 : 0x94A3B8;
    }

    private static boolean hasSubModes(ModuleAction action) {
        return action != ModuleAction.NVG
                && action != ModuleAction.HEADSET
                && action != ModuleAction.GOGGLES
                && action != ModuleAction.VISOR
                && action != ModuleAction.CAMERA;
    }

    private float subTotalSpan() {
        float sectorSpan = (float) (Math.PI * 2.0 / Math.max(1, options.size()));
        return Math.min(sectorSpan - 0.06F, (float) Math.toRadians(114.0));
    }

    private float subCenterAngle(int index) {
        float sectorSpan = (float) (Math.PI * 2.0 / Math.max(1, options.size()));
        return (float) (-Math.PI / 2.0 + index * sectorSpan);
    }

    private static int subSegmentCount(ModuleAction action) {
        return (action == ModuleAction.IR_STROBE || action == ModuleAction.COUNTERWEIGHT) ? 2 : 3;
    }

    private int subModeForSegment(ModuleAction action, int seg, float subCenter) {
        int count = subSegmentCount(action);
        // 下半圆（sin > 0）从左到右对应角度递减，翻转映射保证始终从左到右排列
        int ordered = Math.sin(subCenter) > 0.15F ? (count - 1 - seg) : seg;
        if (action == ModuleAction.IR_STROBE) {
            return ordered == 0 ? HelmetStorage.IR_STROBE_MODE_IR : HelmetStorage.IR_STROBE_MODE_GREEN;
        }
        if (action == ModuleAction.COUNTERWEIGHT) {
            return ordered == 0 ? HelmetStorage.COUNTERWEIGHT_MODE_BOOST : HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED;
        }
        return ordered == 0 ? HelmetStorage.TASK_LIGHT_MODE_RED
                : (ordered == 1 ? HelmetStorage.TASK_LIGHT_MODE_WHITE : HelmetStorage.TASK_LIGHT_MODE_BOTH);
    }

    private static int subSegmentRgb(ModuleAction action, int mode) {
        if (action == ModuleAction.IR_STROBE) {
            return mode == HelmetStorage.IR_STROBE_MODE_OFF ? 0x64748B
                    : (mode == HelmetStorage.IR_STROBE_MODE_IR ? 0xA855F7 : 0x22C55E);
        }
        if (action == ModuleAction.COUNTERWEIGHT) {
            return mode == HelmetStorage.COUNTERWEIGHT_MODE_BOOST ? 0x06B6D4
                    : (mode == HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED ? 0xF59E0B : 0xEF4444);
        }
        return mode == HelmetStorage.TASK_LIGHT_MODE_RED ? 0xEF4444
                : (mode == HelmetStorage.TASK_LIGHT_MODE_WHITE ? 0xF59E0B : 0x38BDF8);
    }

    private static String subModeLangKey(ModuleAction action, int mode) {
        if (action == ModuleAction.IR_STROBE) {
            return mode == HelmetStorage.IR_STROBE_MODE_OFF ? "gui.tacz_bnb.helmet_radial.off"
                    : (mode == HelmetStorage.IR_STROBE_MODE_IR ? "gui.tacz_bnb.helmet_radial.strobe_ir"
                            : "gui.tacz_bnb.helmet_radial.strobe_green");
        }
        if (action == ModuleAction.COUNTERWEIGHT) {
            return mode == HelmetStorage.COUNTERWEIGHT_MODE_BOOST ? "gui.tacz_bnb.helmet_radial.cw_boost"
                    : (mode == HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED ? "gui.tacz_bnb.helmet_radial.cw_isolated"
                            : "gui.tacz_bnb.helmet_radial.cw_cutoff");
        }
        return mode == HelmetStorage.TASK_LIGHT_MODE_RED ? "gui.tacz_bnb.helmet_radial.mode_red"
                : (mode == HelmetStorage.TASK_LIGHT_MODE_WHITE ? "gui.tacz_bnb.helmet_radial.mode_white"
                        : "gui.tacz_bnb.helmet_radial.mode_both");
    }

    private void updateHover(double mouseX, double mouseY) {
        hoveredSubMode = -1;
        if (options.isEmpty()) {
            hoveredIndex = -1;
            subMenuIndex = -1;
            return;
        }
        double cx = this.width / 2.0;
        double cy = this.height / 2.0;
        double dx = mouseX - cx;
        double dy = mouseY - cy;
        double dist = Math.hypot(dx, dy) / getResponsiveScale();
        double angle = Math.atan2(dy, dx);

        // 先检测鼠标是否停留在外圈同心“红灯 / 白灯 / 全开”战术子弧上
        if (subMenuIndex >= 0 && subMenuIndex < options.size()) {
            HelmetOption subOpt = options.get(subMenuIndex);
            if (hasSubModes(subOpt.action()) && subOpt.lightMode() != -2
                    && dist >= OUTER_RADIUS + 1.0) {
                float centerA = subCenterAngle(subMenuIndex);
                float totalSpan = subTotalSpan();
                double delta = Math.atan2(Math.sin(angle - centerA), Math.cos(angle - centerA));
                if (Math.abs(delta) <= totalSpan * 0.5 + 0.10) {
                    hoveredIndex = subMenuIndex;
                    int segCount = subSegmentCount(subOpt.action());
                    double norm = Math.max(0.0, Math.min(0.999, (delta + totalSpan * 0.5) / totalSpan));
                    int seg = Math.max(0, Math.min(segCount - 1, (int) Math.floor(norm * segCount)));
                    hoveredSubMode = subModeForSegment(subOpt.action(), seg, centerA);
                    return;
                }
            }
        }

        if (dist < DEADZONE_RADIUS) {
            hoveredIndex = -1;
            subMenuIndex = -1;
            return;
        }
        if (options.size() == 1) {
            hoveredIndex = 0;
        } else {
            double normAngle = angle < 0 ? angle + Math.PI * 2.0 : angle;
            double sectorSpan = (Math.PI * 2.0) / options.size();
            double shifted = (normAngle + Math.PI / 2.0 + sectorSpan / 2.0) % (Math.PI * 2.0);
            int idx = (int) Math.floor(shifted / sectorSpan);
            hoveredIndex = Math.max(0, Math.min(options.size() - 1, idx));
        }
        HelmetOption cur = options.get(hoveredIndex);
        subMenuIndex = hasSubModes(cur.action()) ? hoveredIndex : -1;
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        updateHover(mouseX, mouseY);
        playHoverTickIfChanged(hoveredIndex, hoveredSubMode);

        float open = updateOpenProgress();
        float uiScale = getResponsiveScale();
        float scale = uiScale * (0.86F + 0.14F * open);
        float cx = this.width / 2.0F;
        float cy = this.height / 2.0F;
        int n = options.size();
        stepHoverWeights(n, hoveredIndex);
        boolean drawSubArc = subMenuIndex >= 0 && subMenuIndex < n
                && hasSubModes(options.get(subMenuIndex).action())
                && options.get(subMenuIndex).lightMode() != -2;

        if (n > 0) {
            float sectorSpan = (float) (Math.PI * 2.0 / n);
            guiGraphics.flush();
            Matrix4f mat = guiGraphics.pose().last().pose();
            beginColorPass();
            try {
                drawTacticalOuterTicks(mat, cx, cy, (OUTER_RADIUS + 4.5F) * scale, open * (drawSubArc ? 0.38F : 0.78F));

                for (int i = 0; i < n; i++) {
                    HelmetOption opt = options.get(i);
                    boolean hovered = (i == hoveredIndex);
                    float hw = getHoverWeight(i);

                    float popIn = 1.4F * hw;
                    float popOut = 3.6F * hw;
                    float rIn = (INNER_RADIUS + popIn) * scale;
                    float rOut = (OUTER_RADIUS + popOut) * scale;

                    float centerAngle = (float) (-Math.PI / 2.0 + i * sectorSpan);
                    float gap = n > 1 ? 0.032F : 0.0F;
                    float startAngle = centerAngle - sectorSpan / 2.0F + gap;
                    float endAngle = centerAngle + sectorSpan / 2.0F - gap;

                    int r = (opt.accentRgb() >> 16) & 0xFF;
                    int g = (opt.accentRgb() >> 8) & 0xFF;
                    int b = opt.accentRgb() & 0xFF;
                    int fillAlpha = Math.round((hovered ? 98.0F : (opt.active() ? 54.0F : 188.0F)) * open);
                    int fillColor = (hovered || opt.active())
                            ? ((fillAlpha << 24) | (r << 16) | (g << 8) | b)
                            : ((fillAlpha << 24) | 0x0B111E);

                    int borderAlpha = Math.round((hovered ? 255.0F : (opt.active() ? 210.0F : 150.0F)) * open);
                    int borderColor = (hovered || opt.active())
                            ? ((borderAlpha << 24) | (r << 16) | (g << 8) | b)
                            : ((borderAlpha << 24) | 0x334155);

                    drawRingSector(mat, cx, cy, rIn, rOut, startAngle, endAngle, fillColor);
                    drawRingSector(mat, cx, cy, rOut - 2.4F, rOut, startAngle, endAngle, borderColor);
                    drawRingSector(mat, cx, cy, rIn, rIn + 1.0F, startAngle, endAngle, scaleAlpha(0x70475569, open));

                    int pct = getOptionBatteryPercent(opt);
                    if (pct >= 0) {
                        float a0 = startAngle + 0.032F;
                        float a1 = endAngle - 0.032F;
                        if (a1 > a0) {
                            float arcIn = rIn + 2.0F * scale;
                            float arcOut = rIn + 4.3F * scale;
                            drawRingSector(mat, cx, cy, arcIn, arcOut, a0, a1, scaleAlpha(0x78060B14, open));
                            if (pct > 0) {
                                int batRgb = pct > 50 ? 0x22D3EE : (pct > 20 ? 0xF59E0B : 0xEF4444);
                                int batAlpha = Math.round((hovered ? 245.0F : 205.0F) * open);
                                float aFill = a0 + (a1 - a0) * (pct / 100.0F);
                                drawRingSector(mat, cx, cy, arcIn, arcOut, a0, aFill, (batAlpha << 24) | batRgb);
                            }
                        }
                    }
                }

                int centerAccent = 0x38BDF8;
                if (hoveredIndex >= 0 && hoveredIndex < n) {
                    centerAccent = options.get(hoveredIndex).accentRgb();
                }
                drawCenterHudDisc(mat, cx, cy, (INNER_RADIUS - 3.0F) * scale, mouseX, mouseY, hoveredIndex >= 0, centerAccent, open);

                // 悬停到左/右盔灯扇区时，同心外圈绘制“红灯 / 白灯 / 全开”三段战术子弧
                if (drawSubArc) {
                    HelmetOption subOpt = options.get(subMenuIndex);
                    float subCenter = subCenterAngle(subMenuIndex);
                    float totalSpan = subTotalSpan();
                    int segCount = subSegmentCount(subOpt.action());
                    float subSpan = totalSpan / (float) segCount;
                    float subRIn = SUB_INNER_RADIUS * scale;
                    float subROut = SUB_OUTER_RADIUS * scale;
                    for (int m = 0; m < segCount; m++) {
                        int mode = subModeForSegment(subOpt.action(), m, subCenter);
                        int rgb = subSegmentRgb(subOpt.action(), mode);
                        float segCenter = subCenter - totalSpan * 0.5F + subSpan * (m + 0.5F);
                        float sA = segCenter - subSpan * 0.5F + 0.018F;
                        float eA = segCenter + subSpan * 0.5F - 0.018F;
                        boolean isHover = hoveredSubMode == mode;
                        boolean isSel = ((subOpt.action() == ModuleAction.IR_STROBE || subOpt.action() == ModuleAction.COUNTERWEIGHT)
                                ? subOpt.lightMode() == mode
                                : (subOpt.active() && subOpt.lightMode() == mode));
                        float segOut = isHover ? (subROut + 2.5F) : subROut;
                        int fill = scaleAlpha(isHover ? ((135 << 24) | rgb) : (isSel ? ((76 << 24) | rgb) : 0xCC0B1120), open);
                        int edge = scaleAlpha((isHover || isSel) ? ((255 << 24) | rgb) : 0xFF334155, open);
                        drawRingSector(mat, cx, cy, subRIn, segOut, sA, eA, fill);
                        drawRingSector(mat, cx, cy, segOut - 2.2F, segOut, sA, eA, edge);
                        drawRingSector(mat, cx, cy, subRIn, subRIn + 1.0F, sA, eA, scaleAlpha(0x7064748B, open));
                    }
                }
            } finally {
                endColorPass();
            }

            int textAlpha = Math.max(24, Math.round(255.0F * open));
            for (int i = 0; i < n; i++) {
                HelmetOption opt = options.get(i);
                float hw = getHoverWeight(i);
                float midRadius = ((INNER_RADIUS + OUTER_RADIUS) * 0.5F + 2.0F * hw) * scale;
                float centerAngle = (float) (-Math.PI / 2.0 + i * sectorSpan);
                float ix = cx + (float) Math.cos(centerAngle) * midRadius;
                float iy = cy + (float) Math.sin(centerAngle) * midRadius;
                renderScaledItem(guiGraphics, opt.icon(), ix, iy - 9.0F * uiScale, (0.90F + 0.12F * hw) * uiScale);

                boolean usable = isElectronicsUsable();
                int labelColor = (textAlpha << 24) | (i == hoveredIndex || opt.active() ? 0xF8FAFC : 0xCBD5E1);
                drawScaledCenteredString(guiGraphics, shortSectorLabel(opt.action()), ix, iy + 5.0F * uiScale, 0.86F * uiScale, labelColor);
                Component stateLine = resolveCenterStateText(opt, usable);
                int stateColor = (textAlpha << 24) | resolveOptionStateRgb(opt, usable);
                drawScaledCenteredString(guiGraphics, stateLine, ix, iy + 14.5F * uiScale, 0.76F * uiScale, stateColor);
            }

            if (drawSubArc) {
                HelmetOption subOpt = options.get(subMenuIndex);
                float subCenter = subCenterAngle(subMenuIndex);
                float totalSpan = subTotalSpan();
                int segCount = subSegmentCount(subOpt.action());
                float subSpan = totalSpan / (float) segCount;
                float subMidR = ((SUB_INNER_RADIUS + SUB_OUTER_RADIUS) * 0.5F) * scale;
                for (int m = 0; m < segCount; m++) {
                    int mode = subModeForSegment(subOpt.action(), m, subCenter);
                    String key = subModeLangKey(subOpt.action(), mode);
                    float segCenter = subCenter - totalSpan * 0.5F + subSpan * (m + 0.5F);
                    float rShift = (hoveredSubMode == mode ? 1.2F : 0.0F) * uiScale;
                    float tx = cx + (float) Math.cos(segCenter) * (subMidR + rShift);
                    float ty = cy + (float) Math.sin(segCenter) * (subMidR + rShift);
                    boolean isHover = hoveredSubMode == mode;
                    boolean isSel = ((subOpt.action() == ModuleAction.IR_STROBE || subOpt.action() == ModuleAction.COUNTERWEIGHT)
                            ? subOpt.lightMode() == mode
                            : (subOpt.active() && subOpt.lightMode() == mode));
                    int col = (textAlpha << 24) | ((isHover || isSel) ? 0xF8FAFC : 0xCBD5E1);
                    drawScaledCenteredString(guiGraphics, Component.translatable(key), tx, ty, 0.82F * uiScale, col);
                }
            }
        }

        int centerTitleCol = (Math.max(24, Math.round(235.0F * open)) << 24) | 0xE2E8F0;
        if (hoveredIndex >= 0 && hoveredIndex < n) {
            HelmetOption cur = options.get(hoveredIndex);
            boolean usable = isElectronicsUsable();
            Component centerState = resolveCenterStateText(cur, usable);
            int pct = getOptionBatteryPercent(cur);
            if (pct >= 0) {
                drawScaledCenteredString(guiGraphics, shortSectorLabel(cur.action()), cx, cy - 10.5F * uiScale, 0.84F * uiScale, centerTitleCol);
                drawScaledCenteredString(guiGraphics, centerState, cx, cy - 0.5F * uiScale, 0.80F * uiScale,
                        (Math.max(24, Math.round(255.0F * open)) << 24) | resolveOptionStateRgb(cur, usable));
                int pctRgb = pct > 50 ? 0x22D3EE : (pct > 20 ? 0xF59E0B : 0xEF4444);
                drawScaledCenteredString(guiGraphics, Component.literal(pct + "%"), cx, cy + 9.5F * uiScale, 0.80F * uiScale,
                        (Math.max(24, Math.round(225.0F * open)) << 24) | pctRgb);
            } else {
                drawScaledCenteredString(guiGraphics, shortSectorLabel(cur.action()), cx, cy - 6.0F * uiScale, 0.86F * uiScale, centerTitleCol);
                drawScaledCenteredString(guiGraphics, centerState, cx, cy + 5.0F * uiScale, 0.84F * uiScale,
                        (Math.max(24, Math.round(255.0F * open)) << 24) | resolveOptionStateRgb(cur, usable));
            }
        } else {
            drawScaledCenteredString(guiGraphics,
                    Component.translatable("gui.tacz_bnb.helmet_radial.short_title"),
                    cx, cy, 0.88F * uiScale, centerTitleCol);
        }

        int hintAlpha = Math.max(24, Math.round(180.0F * open));
        float hintY = cy + (drawSubArc ? (SUB_OUTER_RADIUS + 14.0F) : (OUTER_RADIUS + 16.0F)) * scale;
        drawScaledCenteredString(guiGraphics, Component.translatable("gui.tacz_bnb.helmet_radial.hint"),
                cx, hintY, 0.84F * uiScale, (hintAlpha << 24) | 0x94A3B8);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    private void drawScaledCenteredString(GuiGraphics g, Component text, float x, float y, float textScale, int color) {
        Component styled = TacticalUiWidgets.uiText(text);
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(textScale, textScale, 1.0F);
        g.drawCenteredString(this.font, styled, 0, -4, color);
        g.pose().popPose();
    }

    private static Component shortSectorLabel(ModuleAction action) {
        String suffix = switch (action) {
            case NVG -> "nvg";
            case TASK_LIGHT_LEFT -> "task_light_left";
            case TASK_LIGHT_RIGHT -> "task_light_right";
            case IR_STROBE -> "ir_strobe";
            case HEADSET -> "headset";
            case GOGGLES -> "goggles";
            case VISOR -> "visor";
            case COUNTERWEIGHT -> "counterweight";
            case CAMERA -> "camera";
        };
        return Component.translatable("gui.tacz_bnb.helmet_radial.short." + suffix);
    }

    private Component resolveCenterStateText(HelmetOption opt, boolean usable) {
        Component base = resolveOptionStateText(opt, usable);
        if (!usable || opt.action() == ModuleAction.IR_STROBE || opt.action() == ModuleAction.COUNTERWEIGHT) {
            return base;
        }
        if (hasSubModes(opt.action())) {
            return Component.literal("")
                    .append(base)
                    .append("·")
                    .append(Component.translatable(subModeLangKey(opt.action(), opt.lightMode())));
        }
        return base;
    }

    private int getOptionBatteryPercent(HelmetOption opt) {
        if (opt.action() == ModuleAction.GOGGLES || opt.action() == ModuleAction.VISOR) {
            return -1;
        }
        ItemStack helmet = getEquippedHelmet();
        if (helmet.isEmpty()) {
            return 100;
        }
        ItemStack modStack = HelmetStorage.getModule(helmet, slotForAction(opt.action()));
        if (modStack.isEmpty() || !HelmetStorage.hasBattery(modStack)) {
            return -1;
        }
        return HelmetStorage.getBatteryPercent(modStack);
    }
}
