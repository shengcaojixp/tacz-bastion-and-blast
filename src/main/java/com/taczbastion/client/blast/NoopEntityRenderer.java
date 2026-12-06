package com.taczbastion.client.blast;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.taczbastion.blast.IncendiaryPoolEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;

/**
 * 通用无模型区域实体渲染器（用于 TacticalSmokeCloudEntity 与 IncendiaryPoolEntity）：
 * - 常规烟幕与火海完全交由体积粒子与浓雾管线呈现；
 * - 对高热铝热剂火区（thermiteMult > 1.5）在核心地面绘制轻微脉冲白炽熔渣光斑，强化视觉辨识度。
 */
public class NoopEntityRenderer<T extends Entity> extends EntityRenderer<T> {
    public NoopEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(T entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public boolean shouldRender(T entity, Frustum camera, double camX, double camY, double camZ) {
        if (entity instanceof IncendiaryPoolEntity pool && pool.getThermiteMult() > 1.5F) {
            return super.shouldRender(entity, camera, camX, camY, camZ);
        }
        return false;
    }

    @Override
    public void render(
            T entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        if (!(entity instanceof IncendiaryPoolEntity pool) || pool.getThermiteMult() <= 1.5F) {
            return;
        }
        float intensity = pool.getCurrentIntensity();
        if (intensity <= 0.05F) {
            return;
        }

        float pulse = 0.85F + 0.15F * Mth.sin((entity.tickCount + partialTick) * 0.45F);
        float halfSize = Math.min(0.85F, pool.getCurrentRadius() * 0.28F) * pulse;
        float alpha = Mth.clamp(0.45F * intensity * pulse, 0.0F, 0.55F);

        poseStack.pushPose();
        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.lightning());
        // 外圈橙白熔融辉光 + 核心白炽高亮层
        drawGlowQuad(vc, mat, halfSize, 0.03F, 1.0F, 0.72F, 0.25F, alpha * 0.65F);
        drawGlowQuad(vc, mat, halfSize * 0.52F, 0.04F, 1.0F, 0.96F, 0.84F, alpha);
        poseStack.popPose();
    }

    private static void drawGlowQuad(VertexConsumer vc, Matrix4f mat, float half, float y,
                                     float r, float g, float b, float a) {
        vc.vertex(mat, -half, y, -half).color(r, g, b, a).endVertex();
        vc.vertex(mat, -half, y, half).color(r, g, b, a).endVertex();
        vc.vertex(mat, half, y, half).color(r, g, b, a).endVertex();
        vc.vertex(mat, half, y, -half).color(r, g, b, a).endVertex();
    }
}
