package com.taczbastion.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 右侧全息微倾视角面板变换与反向射线求交工具：
 * - 为右侧悬浮面板构建局部透视投影与 Y/X 轴微偏角（右翼略前、左翼内收），保留文字与边缘微透视立体感；
 * - 同步求逆 3×3 单应矩阵，保证鼠标点击、悬停高亮与拖拽与倾斜画面像素级精确对齐；
 * - 提供 {@link #renderPanelItem(GuiGraphics, ItemStack, float, float, float)} 消除原版 +150 Z 偏移造成的透视错位。
 */
public final class HologramPanelTransform {
    private static final float EYE_DIST = 900.0F;
    private static final float Z_NEAR = 450.0F;
    private static final float Z_FAR = 1800.0F;
    private static final float BASE_TILT_YAW_DEG = 8.5F;

    private final Matrix4f projMatrix = new Matrix4f();
    private final Matrix4f modelViewMatrix = new Matrix4f();
    private final Matrix3f invHomography = new Matrix3f();

    private float screenW = 640.0F;
    private float screenH = 360.0F;
    private float smoothMouseNx = 0.0F;
    private float smoothMouseNy = 0.0F;
    private boolean valid = false;

    public void update(
            int guiWidth,
            int guiHeight,
            float panelX,
            float panelY,
            float panelW,
            float panelH,
            double mouseX,
            double mouseY,
            float openProgress
    ) {
        this.screenW = Math.max(1.0F, guiWidth);
        this.screenH = Math.max(1.0F, guiHeight);

        float pivotX = panelX + panelW * 0.5F;
        float pivotY = panelY + panelH * 0.5F;

        float targetNx = Mth.clamp((float) ((mouseX - pivotX) / Math.max(80.0F, panelW * 0.65F)), -1.0F, 1.0F);
        float targetNy = Mth.clamp((float) ((mouseY - pivotY) / Math.max(80.0F, panelH * 0.65F)), -1.0F, 1.0F);
        this.smoothMouseNx += (targetNx - this.smoothMouseNx) * 0.16F;
        this.smoothMouseNy += (targetNy - this.smoothMouseNy) * 0.16F;

        float slideX = (1.0F - Mth.clamp(openProgress, 0.0F, 1.0F)) * 32.0F;
        float tiltYaw = BASE_TILT_YAW_DEG + this.smoothMouseNx * 1.10F;
        float tiltPitch = -this.smoothMouseNy * 0.45F;

        float s = Z_NEAR / EYE_DIST;
        float hw = this.screenW * 0.5F * s;
        float hh = this.screenH * 0.5F * s;
        this.projMatrix.setFrustum(-hw, hw, hh, -hh, Z_NEAR, Z_FAR);

        this.modelViewMatrix.identity()
                .translate(pivotX - this.screenW * 0.5F + slideX, pivotY - this.screenH * 0.5F, -EYE_DIST)
                .rotate(Axis.YP.rotationDegrees(-tiltYaw))
                .rotate(Axis.XP.rotationDegrees(tiltPitch))
                .translate(-pivotX, -pivotY, 0.0F);

        Matrix4f vp = new Matrix4f(this.projMatrix).mul(this.modelViewMatrix);
        this.invHomography.set(
                vp.m00(), vp.m01(), vp.m03(),
                vp.m10(), vp.m11(), vp.m13(),
                vp.m30(), vp.m31(), vp.m33()
        );
        this.invHomography.invert();
        this.valid = true;
    }

    public boolean screenToPanel(double screenX, double screenY, double[] outGuiXY) {
        if (!this.valid) {
            outGuiXY[0] = screenX;
            outGuiXY[1] = screenY;
            return true;
        }
        float ndcX = (float) ((screenX / this.screenW) * 2.0D - 1.0D);
        float ndcY = (float) (1.0D - (screenY / this.screenH) * 2.0D);
        Vector3f res = this.invHomography.transform(new Vector3f(ndcX, ndcY, 1.0F));
        if (Math.abs(res.z) < 1.0E-5F) {
            return false;
        }
        outGuiXY[0] = res.x / res.z;
        outGuiXY[1] = res.y / res.z;
        return true;
    }

    public void begin(GuiGraphics g) {
        g.flush();
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(this.projMatrix, VertexSorting.DISTANCE_TO_ORIGIN);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        mv.mulPoseMatrix(this.modelViewMatrix);
        RenderSystem.applyModelViewMatrix();
    }

    public void end(GuiGraphics g) {
        g.flush();
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        RenderSystem.clear(256, Minecraft.ON_OSX);
    }

    /**
     * 在透视倾斜面板内绘制物品图标：预先抵消 GuiGraphics.renderItem 默认的 +150 Z 抬升，
     * 避免微缩/常规图标在斜面板下出现前后深度视差漂移或穿进底板后面。
     */
    public static void renderPanelItem(GuiGraphics g, ItemStack stack, float x, float y, float scale) {
        if (stack.isEmpty()) {
            return;
        }
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, -136.0F * scale);
        if (Math.abs(scale - 1.0F) > 1.0E-3F) {
            pose.scale(scale, scale, scale);
        }
        g.renderItem(stack, 0, 0);
        pose.popPose();
    }
}
