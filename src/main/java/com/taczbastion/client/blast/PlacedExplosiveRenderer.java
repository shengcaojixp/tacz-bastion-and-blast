package com.taczbastion.client.blast;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.taczbastion.blast.OrdnanceSpec;
import com.taczbastion.blast.PlacedExplosiveEntity;
import com.taczbastion.client.NvgClientHandler;
import com.taczbastion.client.model.BedrockModelManager;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 已布设爆破实体（21 款 C4 / 阔剑 / 压发雷 / 跳雷 / 破门条）3D 渲染器：
 * - 按附着面法线与放置朝向精确贴合地面、墙面或天花板；
 * - 绘制待机/倒计时状态指示 LED；
 * - 阔剑开启 IR 红外激光时，裸眼仅见极微弱发射窗红点，开启夜视仪（NVG）后清晰显现全段红外激光束与墙面落点！
 */
public class PlacedExplosiveRenderer extends EntityRenderer<PlacedExplosiveEntity> {
    public PlacedExplosiveRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(PlacedExplosiveEntity entity) {
        return BedrockModelManager.INSTANCE.getTexture(entity.getSpec().id());
    }

    @Override
    public void render(
            PlacedExplosiveEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        OrdnanceSpec spec = entity.getSpec();
        Direction face = entity.getAttachedFace();
        float h = spec.hitboxHeight();
        float buryT = (face == Direction.UP) ? Mth.clamp(entity.getBuryProgress(), 0.0F, 1.0F) : 0.0F;

        // 1. 渲染 3D 模型本体与状态 LED（随附着面精确旋转，并在掩埋时直接沉入方块内）
        poseStack.pushPose();
        if (buryT > 0.001F) {
            float maxSink = resolveBuriedSinkMeters(spec);
            poseStack.translate(0.0F, -maxSink * buryT, 0.0F);
        }
        applySurfaceTransform(poseStack, face, entity.getFacingYaw(), h);

        boolean hideFullyBuriedBody = (spec.kind() == OrdnanceSpec.OrdnanceKind.PRESSURE_MINE) && buryT >= 0.999F;
        if (!hideFullyBuriedBody) {
            BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(spec.id());
            if (model != null) {
                ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(spec.id());
                model.renderToBuffer(
                        poseStack,
                        bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture)),
                        packedLight,
                        OverlayTexture.NO_OVERLAY
                );
            }
        }

        if (!(buryT > 0.30F && entity.getState() == PlacedExplosiveEntity.STATE_IDLE)) {
            renderStatusLed(poseStack, bufferSource, entity, spec, h, partialTick);
        }
        poseStack.popPose();

        // 2. 压发地雷完全埋入方块内，仅露出微型钢座与金色绊勾作为极隐蔽地表线索
        if (buryT > 0.35F && spec.kind() == OrdnanceSpec.OrdnanceKind.PRESSURE_MINE) {
            renderBuriedPin(poseStack, bufferSource, entity, buryT, packedLight);
        }

        // 3. 阔剑 IR 红外激光触发线（在世界未旋转局部坐标下绘制，100% 对齐服务端射线检测）
        if (spec.kind() == OrdnanceSpec.OrdnanceKind.CLAYMORE
                && entity.isArmed()
                && entity.isLaserEnabled()
                && entity.getState() == PlacedExplosiveEntity.STATE_IDLE) {
            renderClaymoreLaser(poseStack, bufferSource, entity, spec);
        }
    }

    private static float resolveBuriedSinkMeters(OrdnanceSpec spec) {
        return switch (spec.id()) {
            case "mine_us_m14_toe_popper" -> 2.42F / 16.0F;
            case "mine_ru_pmn2" -> 2.62F / 16.0F;
            case "mine_cn_type72a" -> 2.34F / 16.0F;
            case "mine_us_m16_bouncing" -> 4.02F / 16.0F;
            case "mine_ru_ozm72_bouncing" -> 4.06F / 16.0F;
            case "mine_cn_type69_bouncing" -> 3.96F / 16.0F;
            case "explosive_us_m112_c4" -> 3.04F / 16.0F;
            case "explosive_us_m183_satchel" -> 4.48F / 16.0F;
            case "explosive_ru_sz4_charge" -> 3.02F / 16.0F;
            case "explosive_ru_uz3_thermobaric" -> 3.72F / 16.0F;
            case "explosive_cn_type80_c4" -> 2.86F / 16.0F;
            case "explosive_cn_dsz161_shaped" -> 3.76F / 16.0F;
            default -> Math.max(spec.hitboxHeight() - 0.032F, 0.14F);
        };
    }

    private static void renderBuriedPin(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            PlacedExplosiveEntity entity,
            float buryT,
            int packedLight
    ) {
        BedrockModel pinModel = BedrockModelManager.INSTANCE.getSharedModel("mine_buried_pin");
        if (pinModel == null) {
            return;
        }
        ResourceLocation pinTex = BedrockModelManager.INSTANCE.getTexture("mine_buried_pin");
        float pinScale = Mth.clamp((buryT - 0.35F) / 0.65F, 0.0F, 1.0F);
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - entity.getFacingYaw()));
        poseStack.scale(1.0F, pinScale, 1.0F);
        pinModel.renderToBuffer(
                poseStack,
                bufferSource.getBuffer(RenderType.entityCutoutNoCull(pinTex)),
                packedLight,
                OverlayTexture.NO_OVERLAY
        );
        poseStack.popPose();
    }

    private static void applySurfaceTransform(PoseStack poseStack, Direction face, float yaw, float hitboxHeight) {
        switch (face) {
            case UP -> poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - yaw));
            case DOWN -> {
                poseStack.translate(0.0F, hitboxHeight, 0.0F);
                poseStack.mulPose(Axis.XP.rotationDegrees(180.0F));
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - yaw));
            }
            case NORTH -> {
                poseStack.translate(0.0F, hitboxHeight * 0.5F, 0.08F);
                poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
            }
            case SOUTH -> {
                poseStack.translate(0.0F, hitboxHeight * 0.5F, -0.08F);
                poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            }
            case EAST -> {
                poseStack.translate(-0.08F, hitboxHeight * 0.5F, 0.0F);
                poseStack.mulPose(Axis.ZP.rotationDegrees(-90.0F));
                poseStack.mulPose(Axis.YP.rotationDegrees(-90.0F));
            }
            case WEST -> {
                poseStack.translate(0.08F, hitboxHeight * 0.5F, 0.0F);
                poseStack.mulPose(Axis.ZP.rotationDegrees(90.0F));
                poseStack.mulPose(Axis.YP.rotationDegrees(90.0F));
            }
        }
    }

    private static void renderStatusLed(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            PlacedExplosiveEntity entity,
            OrdnanceSpec spec,
            float hitboxHeight,
            float partialTick
    ) {
        // 压发/跳雷待机隐蔽性高；阔剑在 IR 激光待机时由激光孔微光表达，避免空中多出一颗悬浮红点
        int state = entity.getState();
        boolean armed = entity.isArmed();
        if (spec.kind() == OrdnanceSpec.OrdnanceKind.CLAYMORE
                && armed
                && entity.isLaserEnabled()
                && state == PlacedExplosiveEntity.STATE_IDLE) {
            return;
        }
        float time = entity.tickCount + partialTick;
        int r;
        int g;
        int b;
        int a;
        float size;
        if (state == PlacedExplosiveEntity.STATE_COUNTDOWN) {
            boolean flash = ((int) (time * 0.85F) & 1) == 0;
            r = 255;
            g = flash ? 65 : 25;
            b = 35;
            a = flash ? 235 : 95;
            size = 0.011F;
        } else if (!armed) {
            float pulse = 0.5F + 0.5F * Mth.sin(time * 0.45F);
            r = 255;
            g = 175;
            b = 30;
            a = Math.round(70 + 140 * pulse);
            size = 0.0095F;
        } else {
            boolean subtleMine = spec.kind() == OrdnanceSpec.OrdnanceKind.PRESSURE_MINE
                    || spec.kind() == OrdnanceSpec.OrdnanceKind.BOUNCING_MINE;
            if (subtleMine) {
                return;
            }
            float pulse = 0.5F + 0.5F * Mth.sin(time * 0.14F);
            r = 225;
            g = 30;
            b = 30;
            a = Math.round(75 + 115 * pulse);
            size = 0.008F;
        }

        VertexConsumer vc = bufferSource.getBuffer(ExplosiveRenderTypes.TRANSLUCENT_QUADS);
        float[] ledPos = resolveLedLocalPos(spec);
        ExplosiveRenderTypes.drawGlowDot(poseStack, vc, ledPos[0], ledPos[1], ledPos[2], size, r, g, b, a);
    }

    private static float[] resolveLedLocalPos(OrdnanceSpec spec) {
        return switch (spec.id()) {
            case "breach_us_m11_frame" -> new float[]{0.0F, 0.082F, -0.066F};
            case "breach_ru_kz6_strip" -> new float[]{0.292F, 0.086F, 0.0F};
            case "breach_cn_pbc18_charge" -> new float[]{-0.047F, 0.062F, -0.108F};
            case "explosive_us_m112_c4" -> new float[]{0.129F, 0.178F, -0.040F};
            case "explosive_us_m183_satchel" -> new float[]{-0.047F, 0.278F, -0.034F};
            case "explosive_ru_sz4_charge" -> new float[]{0.127F, 0.177F, -0.056F};
            case "explosive_ru_uz3_thermobaric" -> new float[]{0.034F, 0.225F, -0.031F};
            case "explosive_cn_type80_c4" -> new float[]{0.138F, 0.170F, -0.048F};
            case "explosive_cn_dsz161_shaped" -> new float[]{0.131F, 0.235F, -0.050F};
            case "mine_us_m18a1_claymore" -> new float[]{0.120F, 0.240F, -0.070F};
            case "mine_us_m18a2_wide" -> new float[]{-0.122F, 0.240F, -0.070F};
            case "mine_ru_mon50" -> new float[]{0.120F, 0.250F, -0.072F};
            case "mine_ru_mon90" -> new float[]{0.222F, 0.398F, -0.060F};
            case "mine_cn_type66" -> new float[]{0.178F, 0.332F, -0.054F};
            case "mine_cn_glj08_smart" -> new float[]{0.0F, 0.340F, -0.052F};
            default -> new float[]{0.0F, Math.min(0.14F, spec.hitboxHeight() * 0.65F), 0.0F};
        };
    }

    private static void renderClaymoreLaser(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            PlacedExplosiveEntity entity,
            OrdnanceSpec spec
    ) {
        Vec3 localStart = entity.getLaserOrigin().subtract(entity.position());
        float beamDist = Math.max(0.10F, entity.getLaserEndDist());
        Vec3 localEnd = localStart.add(entity.getForwardVector().scale(beamDist));
        VertexConsumer vc = bufferSource.getBuffer(ExplosiveRenderTypes.TRANSLUCENT_QUADS);

        boolean nvgOn = NvgClientHandler.isFirstPersonNvgActive();
        if (!nvgOn) {
            // 裸眼状态隐藏红外束，仅在发射窗光学镜头中心保留极小微红反光
            ExplosiveRenderTypes.drawGlowDot(
                    poseStack, vc,
                    (float) localStart.x, (float) localStart.y, (float) localStart.z,
                    0.0075F, 210, 24, 24, 95
            );
            return;
        }

        int rgb = spec.laserColorRgb() != 0 ? spec.laserColorRgb() : 0xFF2222;
        int rr = (rgb >> 16) & 0xFF;
        int gg = (rgb >> 8) & 0xFF;
        int bb = rgb & 0xFF;

        // 夜视仪下清晰显现高对比红外光束与墙面照射落点
        ExplosiveRenderTypes.drawBeamQuad(poseStack, vc, localStart, localEnd, 0.018F, rr, gg, bb, 95);
        ExplosiveRenderTypes.drawBeamQuad(poseStack, vc, localStart, localEnd, 0.005F, 255, 225, 225, 225);
        ExplosiveRenderTypes.drawGlowDot(
                poseStack, vc,
                (float) localEnd.x, (float) localEnd.y, (float) localEnd.z,
                0.032F, 255, 95, 95, 215
        );
    }
}
