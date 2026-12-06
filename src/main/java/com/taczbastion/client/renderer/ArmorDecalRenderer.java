package com.taczbastion.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.armor.HelmetCoverageProfile;
import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.PlateCarrierStorage;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * 通用半透明弹痕贴花渲染器：
 * 根据护具 NBT 中记录的真实命中相对坐标，在躯干/头盔外表面动态绘制半透明弹孔与撕裂纤维贴花，
 * 彻底摆脱在每个 3D 模型里硬编码 18 个 scar_* 骨骼的限制。
 */
public final class ArmorDecalRenderer {
    private static final ResourceLocation DECAL_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "textures/model/bullet_scar_decal.png");
    private static final float HALF_SIZE = 0.58F / 16.0F; // 约 1.16px 宽的像素风弹痕贴花，避免在盔壳边缘悬空

    private ArmorDecalRenderer() {
    }

    public static void renderTorsoDecals(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            int[] decals,
            boolean hasFrontPlate,
            boolean hasBackPlate,
            boolean hasFrontPouchFill
    ) {
        if (decals == null || decals.length == 0) {
            return;
        }
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityTranslucent(DECAL_TEXTURE));
        for (int packed : decals) {
            boolean frontHit = PlateCarrierStorage.isDecalFront(packed);
            float normX = PlateCarrierStorage.getDecalNormX(packed);
            float normY = PlateCarrierStorage.getDecalNormY(packed);
            float rotDeg = PlateCarrierStorage.getDecalRotDeg(packed);

            float xPx = (normX - 0.5F) * 7.2F;
            float yPx = 1.9F + normY * 8.3F;
            float zPx;
            if (frontHit) {
                zPx = -3.08F;
                if (hasFrontPlate) {
                    zPx -= 0.62F;
                }
                if (hasFrontPouchFill && yPx < 6.6F) {
                    zPx -= 0.68F;
                }
            } else {
                zPx = hasBackPlate ? 3.68F : 3.08F;
            }

            drawDecalQuad(poseStack, consumer, packedLight, overlayCoords,
                    xPx / 16.0F, yPx / 16.0F, zPx / 16.0F, frontHit ? 0.0F : 180.0F, rotDeg);
        }
    }

    public static void renderHelmetDecals(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            int[] decals
    ) {
        renderHelmetDecals(poseStack, bufferSource, packedLight, overlayCoords, decals, false, false, "");
    }

    public static void renderHelmetDecals(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            int[] decals,
            boolean hasVisor,
            boolean visorDown
    ) {
        renderHelmetDecals(poseStack, bufferSource, packedLight, overlayCoords, decals, hasVisor, visorDown, "");
    }

    public static void renderHelmetDecals(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            int[] decals,
            boolean hasVisor,
            boolean visorDown,
            String modelKey
    ) {
        renderHelmetDecals(poseStack, bufferSource, packedLight, overlayCoords, decals, hasVisor, visorDown, modelKey, "");
    }

    public static void renderHelmetDecals(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            int[] decals,
            boolean hasVisor,
            boolean visorDown,
            String modelKey,
            String visorKey
    ) {
        if (decals == null || decals.length == 0) {
            return;
        }
        HelmetCoverageProfile coverage = HelmetCoverageProfile.of(modelKey);
        HelmetModuleSpec visorSpec = HelmetModuleSpec.of(visorKey);
        HelmetModuleSpec.VisorCoverage visorCov = visorSpec != null
                ? visorSpec.visorCoverage()
                : (hasVisor ? HelmetModuleSpec.VisorCoverage.FULL_FACE : HelmetModuleSpec.VisorCoverage.NONE);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityTranslucent(DECAL_TEXTURE));
        for (int packed : decals) {
            int side = PlateCarrierStorage.getDecalSide(packed);
            boolean frontHit = side == PlateCarrierStorage.DECAL_SIDE_FRONT;
            float normX = PlateCarrierStorage.getDecalNormX(packed);
            float normY = PlateCarrierStorage.getDecalNormY(packed);
            float rotDeg = PlateCarrierStorage.getDecalRotDeg(packed);

            float rawYPx = 0.4F + normY * 7.4F;
            boolean isSideHit = side == PlateCarrierStorage.DECAL_SIDE_LEFT || side == PlateCarrierStorage.DECAL_SIDE_RIGHT;
            float sideZApprox = -(normX - 0.5F) * 6.8F;
            boolean onFrontVisor = hasVisor && frontHit && switch (visorCov) {
                case LOWER_MANDIBLE -> rawYPx < 2.02F;
                case UPPER_EYE -> rawYPx >= 1.90F && rawYPx < 5.35F;
                case FULL_FACE -> rawYPx < 5.35F;
                case NONE -> false;
            };
            boolean onSideVisor = hasVisor && isSideHit && sideZApprox < -1.25F && switch (visorCov) {
                case LOWER_MANDIBLE -> rawYPx < 2.05F;
                case FULL_FACE -> rawYPx < 5.35F && sideZApprox < -3.40F;
                default -> false;
            };
            boolean onVisor = onFrontVisor || onSideVisor;
            float yPx;
            if (onVisor) {
                yPx = rawYPx;
            } else if (frontHit) {
                float approxAbsXPx = Math.abs((normX - 0.5F) * 6.8F);
                float minFrontY = approxAbsXPx > 2.0F ? (coverage.sideMinYPx() + 0.35F) : 5.35F;
                yPx = Math.max(minFrontY, rawYPx);
            } else if (isSideHit) {
                yPx = Math.max(coverage.sideMinYPx() + 0.35F, rawYPx);
            } else {
                yPx = Math.max(coverage.backMinYPx() + 0.35F, rawYPx);
            }

            float xPx;
            float zPx;
            float yawDeg;
            if (side == PlateCarrierStorage.DECAL_SIDE_LEFT) {
                xPx = onSideVisor ? -4.92F : -4.58F;
                zPx = sideZApprox;
                yawDeg = 90.0F;
            } else if (side == PlateCarrierStorage.DECAL_SIDE_RIGHT) {
                xPx = onSideVisor ? 4.92F : 4.58F;
                zPx = sideZApprox;
                yawDeg = -90.0F;
            } else if (frontHit) {
                xPx = (normX - 0.5F) * 6.8F;
                if (onVisor) {
                    float baseZ = switch (visorKey == null ? "" : visorKey) {
                        case "helmet_mod_visor_opscore_mandible", "helmet_mod_visor_caiman_mandible" -> -5.20F;
                        case "helmet_mod_visor_opscore_stepin" -> -5.74F;
                        case "helmet_mod_visor_exfil_ballistic" -> -5.84F;
                        case "helmet_mod_visor_batlskin_viper" -> -5.94F;
                        default -> -5.66F;
                    };
                    if ("helmet_mod_visor_opscore_mandible".equals(visorKey)
                            && Math.abs(xPx) <= 1.95F && yPx <= 1.60F) {
                        baseZ = -5.38F;
                    } else if ("helmet_mod_visor_caiman_mandible".equals(visorKey)
                            && Math.abs(xPx) <= 1.60F && yPx <= 1.76F) {
                        baseZ = -5.50F;
                    }
                    float absX = Math.abs(xPx);
                    if (absX > 2.4F) {
                        baseZ += (absX - 2.4F) * 0.28F;
                        yawDeg = xPx > 0.0F ? -14.0F : 14.0F;
                    } else {
                        yawDeg = 0.0F;
                    }
                    zPx = baseZ;
                } else {
                    zPx = -4.58F;
                    yawDeg = 0.0F;
                }
            } else {
                xPx = (normX - 0.5F) * 6.8F;
                zPx = 4.58F;
                yawDeg = 180.0F;
            }

            if (!onVisor) {
                HelmetSurfaceSnapper.SnappedPos snapped = HelmetSurfaceSnapper.snap(modelKey, side, xPx, yPx, zPx);
                xPx = snapped.xPx();
                yPx = snapped.yPx();
                zPx = snapped.zPx();
            }

            if (onVisor && !visorDown) {
                // 面罩翻起时，弹孔跟随 visor_flip 绕枢轴 [0, 5.2, -0.5] 同步向上旋转 52°
                poseStack.pushPose();
                poseStack.translate(0.0F, 5.2F / 16.0F, -0.5F / 16.0F);
                poseStack.mulPose(Axis.XP.rotationDegrees(52.0F));
                poseStack.translate(0.0F, -5.2F / 16.0F, 0.5F / 16.0F);
                drawDecalQuad(poseStack, consumer, packedLight, overlayCoords,
                        xPx / 16.0F, yPx / 16.0F, zPx / 16.0F, yawDeg, rotDeg);
                poseStack.popPose();
            } else {
                drawDecalQuad(poseStack, consumer, packedLight, overlayCoords,
                        xPx / 16.0F, yPx / 16.0F, zPx / 16.0F, yawDeg, rotDeg);
            }
        }
    }

    private static void drawDecalQuad(
            PoseStack poseStack,
            VertexConsumer consumer,
            int packedLight,
            int overlayCoords,
            float x,
            float y,
            float z,
            float yawDeg,
            float rotDeg
    ) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        if (yawDeg != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
        }
        // 对齐 90° 步进旋转，保证贴花像素边缘与 Minecraft 方块纹理保持横平竖直
        float snappedDeg = Math.round(rotDeg / 90.0F) * 90.0F;
        poseStack.mulPose(Axis.ZP.rotationDegrees(snappedDeg));

        Matrix4f pose = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();
        float s = HALF_SIZE;

        // 朝向 -Z（正立 Bedrock 坐标系前方）
        consumer.vertex(pose, -s, -s, 0.0F).color(255, 255, 255, 255).uv(0.0F, 1.0F)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, s, -s, 0.0F).color(255, 255, 255, 255).uv(1.0F, 1.0F)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, s, s, 0.0F).color(255, 255, 255, 255).uv(1.0F, 0.0F)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, -s, s, 0.0F).color(255, 255, 255, 255).uv(0.0F, 0.0F)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();

        poseStack.popPose();
    }
}
