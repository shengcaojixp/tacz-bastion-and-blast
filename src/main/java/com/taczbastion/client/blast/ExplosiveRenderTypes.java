package com.taczbastion.client.blast;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 爆破与布设系统通用几何体 RenderType 与三维光束/标线绘制工具：
 * 用于绘制阔剑夜视仪可见 IR 红外激光束、绊线钢丝、状态 LED 及部署扇面预览。
 */
public final class ExplosiveRenderTypes extends RenderStateShard {
    public static final RenderType TRANSLUCENT_QUADS = createTranslucentQuads();

    private ExplosiveRenderTypes() {
        super("tacz_bnb_explosive_render_types", () -> {}, () -> {});
    }

    private static RenderType createTranslucentQuads() {
        RenderType.CompositeState state = RenderType.CompositeState.builder()
                .setShaderState(POSITION_COLOR_SHADER)
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setDepthTestState(LEQUAL_DEPTH_TEST)
                .setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL)
                .createCompositeState(false);
        return RenderType.create(
                "tacz_bnb_explosive_quads",
                DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS,
                512,
                false,
                true,
                state
        );
    }

    /**
     * 在任意三维两点之间绘制双正交十字交叉扁带（确保任意视角均清晰可见、无消隐死角）。
     */
    public static void drawBeamQuad(
            PoseStack poseStack,
            VertexConsumer vc,
            Vec3 start,
            Vec3 end,
            float halfWidth,
            int r,
            int g,
            int b,
            int a
    ) {
        Vec3 dir = end.subtract(start);
        if (dir.lengthSqr() < 1.0E-8D) {
            return;
        }
        Vec3 d = dir.normalize();
        Vec3 refUp = Math.abs(d.y) < 0.95D ? new Vec3(0.0D, 1.0D, 0.0D) : new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 side1 = d.cross(refUp).normalize().scale(halfWidth);
        Vec3 side2 = d.cross(side1).normalize().scale(halfWidth);

        Matrix4f mat = poseStack.last().pose();
        emitQuad(mat, vc, start.subtract(side1), start.add(side1), end.add(side1), end.subtract(side1), r, g, b, a);
        emitQuad(mat, vc, start.subtract(side2), start.add(side2), end.add(side2), end.subtract(side2), r, g, b, a);
    }

    /**
     * 在局部点位绘制三轴正交自发光光点（用于炸药 LED、激光发射窗与激光落点光斑）。
     */
    public static void drawGlowDot(
            PoseStack poseStack,
            VertexConsumer vc,
            float cx,
            float cy,
            float cz,
            float radius,
            int r,
            int g,
            int b,
            int a
    ) {
        Matrix4f mat = poseStack.last().pose();
        // XY 平面
        vc.vertex(mat, cx - radius, cy - radius, cz).color(r, g, b, a).endVertex();
        vc.vertex(mat, cx + radius, cy - radius, cz).color(r, g, b, a).endVertex();
        vc.vertex(mat, cx + radius, cy + radius, cz).color(r, g, b, a).endVertex();
        vc.vertex(mat, cx - radius, cy + radius, cz).color(r, g, b, a).endVertex();
        // XZ 平面
        vc.vertex(mat, cx - radius, cy, cz - radius).color(r, g, b, a).endVertex();
        vc.vertex(mat, cx + radius, cy, cz - radius).color(r, g, b, a).endVertex();
        vc.vertex(mat, cx + radius, cy, cz + radius).color(r, g, b, a).endVertex();
        vc.vertex(mat, cx - radius, cy, cz + radius).color(r, g, b, a).endVertex();
        // YZ 平面
        vc.vertex(mat, cx, cy - radius, cz - radius).color(r, g, b, a).endVertex();
        vc.vertex(mat, cx, cy + radius, cz - radius).color(r, g, b, a).endVertex();
        vc.vertex(mat, cx, cy + radius, cz + radius).color(r, g, b, a).endVertex();
        vc.vertex(mat, cx, cy - radius, cz + radius).color(r, g, b, a).endVertex();
    }

    public static void emitQuad(
            Matrix4f mat,
            VertexConsumer vc,
            Vec3 p0,
            Vec3 p1,
            Vec3 p2,
            Vec3 p3,
            int r,
            int g,
            int b,
            int a
    ) {
        vc.vertex(mat, (float) p0.x, (float) p0.y, (float) p0.z).color(r, g, b, a).endVertex();
        vc.vertex(mat, (float) p1.x, (float) p1.y, (float) p1.z).color(r, g, b, a).endVertex();
        vc.vertex(mat, (float) p2.x, (float) p2.y, (float) p2.z).color(r, g, b, a).endVertex();
        vc.vertex(mat, (float) p3.x, (float) p3.y, (float) p3.z).color(r, g, b, a).endVertex();
    }
}
