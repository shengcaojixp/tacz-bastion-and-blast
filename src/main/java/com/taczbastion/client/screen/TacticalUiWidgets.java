package com.taczbastion.client.screen;

import com.taczbastion.TaczBastionMod;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

/**
 * 战术改装终端共享 UI 绘制工具（被 HelmetScreen / PlateCarrierScreen / ChestRigScreen / LinkedDummyConfigScreen / BastionConfigScreen 共用），
 * 消除各界面间重复复制粘贴的边框、角标、蓝图网格、翻页箭头与文本截断逻辑。
 */
public final class TacticalUiWidgets {
    public static final ResourceLocation UI_FONT =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "tactical_ui");
    public static final Style UI_STYLE = Style.EMPTY.withFont(UI_FONT);

    private TacticalUiWidgets() {
    }

    /** 包装纯字符串为高分辨率战术 UI 字体组件。 */
    public static MutableComponent uiText(String text) {
        return Component.literal(text == null ? "" : text).withStyle(UI_STYLE);
    }

    /** 将现有文本组件附加高分辨率战术 UI 字体样式（保留颜色与格式）。 */
    public static MutableComponent uiText(Component text) {
        return text.copy().withStyle(s -> s.withFont(UI_FONT));
    }

    /** 绘制标准深空战术终端主面板框架与顶部青色分割线。 */
    public static void drawTerminalFrame(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFF0E1116);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF1D222B);
        g.fill(x + 2, y + 2, x + w - 2, y + 19, 0xFF14181F);
        g.fill(x + 2, y + 19, x + w - 2, y + 20, 0xFF38BDF8);
    }

    /** 绘制带淡青 18×18 网格与四角括号的 3D 蓝图展示台背板。 */
    public static void drawBlueprintStage(GuiGraphics g, int sx, int sy, int sw, int sh, int bracketLen) {
        g.fill(sx, sy, sx + sw, sy + sh, 0xFF0B0F15);
        for (int gx = sx + 18; gx < sx + sw; gx += 18) {
            g.fill(gx, sy + 1, gx + 1, sy + sh - 1, 0x1438BDF8);
        }
        for (int gy = sy + 18; gy < sy + sh; gy += 18) {
            g.fill(sx + 1, gy, sx + sw - 1, gy + 1, 0x1438BDF8);
        }
        drawCornerBrackets(g, sx, sy, sw, sh, bracketLen, 0xAA38BDF8);
    }

    /** 绘制 1px 矩形描边。 */
    public static void drawOutline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    /** 绘制四角战术括号。 */
    public static void drawCornerBrackets(GuiGraphics g, int x, int y, int w, int h, int len, int color) {
        g.fill(x, y, x + len, y + 1, color);
        g.fill(x, y, x + 1, y + len, color);
        g.fill(x + w - len, y, x + w, y + 1, color);
        g.fill(x + w - 1, y, x + w, y + len, color);
        g.fill(x, y + h - 1, x + len, y + h, color);
        g.fill(x, y + h - len, x + 1, y + h, color);
        g.fill(x + w - len, y + h - 1, x + w, y + h, color);
        g.fill(x + w - 1, y + h - len, x + w, y + h, color);
    }

    /** 绘制列表上下翻页小三角箭头。 */
    public static void drawScrollArrow(GuiGraphics g, int cx, int tipY, boolean up, int color) {
        int dir = up ? 1 : -1;
        g.fill(cx, tipY, cx + 1, tipY + 1, color);
        g.fill(cx - 1, tipY + dir, cx + 2, tipY + dir + 1, color);
        g.fill(cx - 2, tipY + dir * 2, cx + 3, tipY + dir * 2 + 1, color);
    }

    /** 按像素宽度截断文本并附带省略号。 */
    public static String trimToWidth(Font font, String text, int maxPx) {
        if (text == null || font.width(text) <= maxPx) {
            return text == null ? "" : text;
        }
        String trimmed = font.plainSubstrByWidth(text, Math.max(8, maxPx - 6));
        return trimmed + "…";
    }

    /** 使用高分辨率战术 UI 字体按实际测量宽度截断文本并附带省略号。 */
    public static Component trimUiToWidth(Font font, String text, int maxPx) {
        String safe = text == null ? "" : text;
        if (font.width(uiText(safe)) <= maxPx) {
            return uiText(safe);
        }
        String trimmed = font.getSplitter().plainHeadByWidth(safe, Math.max(8, maxPx - 6), UI_STYLE);
        return uiText(trimmed + "…");
    }

    /** 使用高分辨率战术 UI 字体按实际测量宽度截断组件文本并附带省略号。 */
    public static Component trimUiToWidth(Font font, Component text, int maxPx) {
        return trimUiToWidth(font, text.getString(), maxPx);
    }
}
