package com.taczbastion.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/**
 * 战术圆形轮盘通用基类（长按 B 携行具轮盘 & 长按 N 头盔轮盘共用）：
 * 提供快速展开缓动、扇区悬停平滑浮出、360° 战术刻度外环、中心准星指针与机械拨盘音效。
 */
public abstract class BaseTacticalRadialScreen extends Screen {
    private static final int ARC_STEPS = 40;
    private static final float OPEN_DURATION_MS = 130.0F;

    private final long openedAtMs = System.currentTimeMillis();
    private long lastFrameNs = System.nanoTime();
    private float[] hoverWeights = new float[0];
    private int lastClickSoundSector = -1;
    private int lastClickSoundSub = -1;
    private boolean openSoundPlayed = false;

    protected BaseTacticalRadialScreen(Component title) {
        super(title);
    }

    @Override
    protected void init() {
        super.init();
        if (!openSoundPlayed) {
            openSoundPlayed = true;
            TacticalUiSounds.playRadialOpen();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    protected float updateOpenProgress() {
        float t = Math.max(0.0F, Math.min(1.0F, (System.currentTimeMillis() - openedAtMs) / OPEN_DURATION_MS));
        float inv = 1.0F - t;
        return 1.0F - inv * inv * inv;
    }

    /**
     * 按当前屏幕逻辑高度自适应缩放轮盘（解决界面尺寸 1/2 时轮盘过小的问题，3/4 时保持 1.0x 原尺寸）。
     */
    protected float getResponsiveScale() {
        return Math.max(1.0F, Math.min(2.2F, this.height / 290.0F));
    }

    protected void stepHoverWeights(int totalCount, int hoveredIndex) {
        if (hoverWeights.length != totalCount) {
            hoverWeights = new float[totalCount];
        }
        long now = System.nanoTime();
        float dt = Math.min(0.05F, Math.max(0.001F, (now - lastFrameNs) / 1.0e9F));
        lastFrameNs = now;
        for (int i = 0; i < totalCount; i++) {
            boolean hovered = (i == hoveredIndex);
            float target = hovered ? 1.0F : 0.0F;
            float speed = hovered ? 22.0F : 16.0F;
            hoverWeights[i] += (target - hoverWeights[i]) * Math.min(1.0F, dt * speed);
        }
    }

    protected float getHoverWeight(int index) {
        return (index >= 0 && index < hoverWeights.length) ? hoverWeights[index] : 0.0F;
    }

    protected void playHoverTickIfChanged(int hoveredSector, int hoveredSub) {
        if (hoveredSector != lastClickSoundSector || hoveredSub != lastClickSoundSub) {
            lastClickSoundSector = hoveredSector;
            lastClickSoundSub = hoveredSub;
            if (hoveredSector >= 0 || hoveredSub >= 0) {
                TacticalUiSounds.playRadialHover(hoveredSub >= 0);
            }
        }
    }

    /**
     * 在外圈绘制极细的 360° 战术刻度环与主轴十字短线，增强军用光学 HUD 层次感。
     */
    protected static void drawTacticalOuterTicks(
            Matrix4f mat,
            float cx,
            float cy,
            float tickRadius,
            float alphaScale
    ) {
        int aMinor = Math.round(52.0F * alphaScale);
        int aMajor = Math.round(115.0F * alphaScale);
        int minorCol = (aMinor << 24) | 0x94A3B8;
        int majorCol = (aMajor << 24) | 0xCBD5E1;

        drawRingSector(mat, cx, cy, tickRadius - 0.6F, tickRadius, 0.0F, (float) (Math.PI * 2.0), minorCol);

        int totalTicks = 72;
        for (int i = 0; i < totalTicks; i++) {
            float angle = (float) (i * (Math.PI * 2.0 / totalTicks));
            boolean major = (i % 6 == 0);
            float len = major ? 4.5F : 2.2F;
            float halfW = major ? 0.0075F : 0.0045F;
            drawRingSector(mat, cx, cy, tickRadius + 1.0F, tickRadius + 1.0F + len,
                    angle - halfW, angle + halfW, major ? majorCol : minorCol);
        }
    }

    /**
     * 绘制中心死区暗玻璃圆盘、细描边与实时指向鼠标方向的短弧指针。
     */
    protected static void drawCenterHudDisc(
            Matrix4f mat,
            float cx,
            float cy,
            float radius,
            double mouseX,
            double mouseY,
            boolean hasActiveHover,
            int accentRgb,
            float alphaScale
    ) {
        int bgAlpha = Math.round(212.0F * alphaScale);
        int rimAlpha = Math.round((hasActiveHover ? 230.0F : 145.0F) * alphaScale);
        int rimRgb = hasActiveHover ? accentRgb : 0x475569;

        drawRingSector(mat, cx, cy, 0.0F, radius, 0.0F, (float) (Math.PI * 2.0), (bgAlpha << 24) | 0x0A101B);
        drawRingSector(mat, cx, cy, radius - 1.4F, radius, 0.0F, (float) (Math.PI * 2.0), (rimAlpha << 24) | rimRgb);

        // 极简微弱十字刻痕
        int crossCol = (Math.round(58.0F * alphaScale) << 24) | 0x94A3B8;
        for (int k = 0; k < 4; k++) {
            float a = (float) (k * Math.PI * 0.5);
            drawRingSector(mat, cx, cy, radius - 5.5F, radius - 2.2F, a - 0.025F, a + 0.025F, crossCol);
        }

        // 指针短弧：当鼠标离开中心死区时高亮指向当前方向
        double dx = mouseX - cx;
        double dy = mouseY - cy;
        if (Math.hypot(dx, dy) >= 8.0) {
            float ptrAngle = (float) Math.atan2(dy, dx);
            int ptrAlpha = Math.round((hasActiveHover ? 255.0F : 140.0F) * alphaScale);
            int ptrCol = (ptrAlpha << 24) | (hasActiveHover ? accentRgb : 0xCBD5E1);
            drawRingSector(mat, cx, cy, radius + 0.6F, radius + 2.8F, ptrAngle - 0.16F, ptrAngle + 0.16F, ptrCol);
        }
    }

    protected static void renderScaledItem(GuiGraphics guiGraphics, ItemStack stack, float centerX, float centerY, float scale) {
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(centerX, centerY, 0.0F);
        guiGraphics.pose().scale(scale, scale, scale);
        guiGraphics.renderItem(stack, -8, -8);
        guiGraphics.pose().popPose();
    }

    protected static int scaleAlpha(int argb, float alphaScale) {
        int a = (argb >>> 24) & 0xFF;
        int scaled = Math.max(0, Math.min(255, Math.round(a * alphaScale)));
        return (scaled << 24) | (argb & 0x00FFFFFF);
    }

    protected static void drawRingSector(
            Matrix4f matrix,
            float cx,
            float cy,
            float rIn,
            float rOut,
            float startAngle,
            float endAngle,
            int argb
    ) {
        float a = ((argb >>> 24) & 0xFF) / 255.0F;
        if (a <= 0.002F) {
            return;
        }
        float r = ((argb >>> 16) & 0xFF) / 255.0F;
        float g = ((argb >>> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        try {
            buffer.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);

            for (int s = 0; s <= ARC_STEPS; s++) {
                float t = (float) s / ARC_STEPS;
                float angle = startAngle + (endAngle - startAngle) * t;
                float cos = (float) Math.cos(angle);
                float sin = (float) Math.sin(angle);
                buffer.vertex(matrix, cx + cos * rOut, cy + sin * rOut, 0.0F).color(r, g, b, a).endVertex();
                buffer.vertex(matrix, cx + cos * rIn, cy + sin * rIn, 0.0F).color(r, g, b, a).endVertex();
            }
            tesselator.end();
        } finally {
            if (buffer.building()) {
                buffer.discard();
            }
        }
    }

    protected static void beginColorPass() {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
    }

    protected static void endColorPass() {
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }
}
