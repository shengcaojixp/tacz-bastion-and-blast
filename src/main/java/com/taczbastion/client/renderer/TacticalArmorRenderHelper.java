package com.taczbastion.client.renderer;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.api.BastionApi;
import com.taczbastion.api.client.BastionClientApi;
import com.taczbastion.armor.ArmorVisibilityState;
import com.taczbastion.client.model.ArmorModelPoseHelper;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.item.PlateCarrierStorage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 玩家/人形实体 3D 护具渲染公共逻辑：
 * 被 Curios 渲染器与原版装备栏渲染层共同复用，避免重复代码。
 */
public final class TacticalArmorRenderHelper {
    private TacticalArmorRenderHelper() {
    }

    public static void renderEquippedPiece(
            LivingEntity entity,
            ItemStack stack,
            String modelKey,
            TacticalCurioRenderer.AttachType attachType,
            HumanoidModel<?> humanoid,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            float partialTicks,
            ItemStack visibleCarrierForRig
    ) {
        if (entity instanceof Player player && !ArmorVisibilityState.isTacticalDisplayEnabled(player)) {
            return;
        }
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }

        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);
        int overlayCoords = LivingEntityRenderer.getOverlayCoords(entity, 0.0F);
        ArmorModelPoseHelper.applyForStack(model, modelKey, stack);
        if (attachType != TacticalCurioRenderer.AttachType.BODY) {
            ArmorModelPoseHelper.applyHumanoidArticulation(model, modelKey, humanoid);
        }

        poseStack.pushPose();
        if (attachType == TacticalCurioRenderer.AttachType.HEAD) {
            humanoid.head.translateAndRotate(poseStack);
            poseStack.scale(-1.0F, -1.0F, 1.0F);
        } else {
            humanoid.body.translateAndRotate(poseStack);
            poseStack.translate(0.0F, 12.0F / 16.0F, 0.0F);
            poseStack.scale(-1.0F, -1.0F, 1.0F);

            if (attachType == TacticalCurioRenderer.AttachType.CHEST_RIG && !visibleCarrierForRig.isEmpty()) {
                ArmorModelPoseHelper.applyChestRigOverlayTransform(
                        poseStack,
                        BastionApi.getChestRigOverlayProfile(visibleCarrierForRig),
                        PlateCarrierStorage.hasPlate(visibleCarrierForRig, PlateCarrierStorage.SLOT_FRONT),
                        PlateCarrierStorage.hasPlate(visibleCarrierForRig, PlateCarrierStorage.SLOT_BACK),
                        PlateCarrierStorage.getCarrierPouchFillMask(visibleCarrierForRig) != 0
                );
            }
        }

        BastionClientApi.invokeArmorArticulationHooks(
                entity, stack, modelKey, attachType, model, humanoid, poseStack, partialTicks
        );

        boolean translucent = "helmet_zsh1_2m".equals(modelKey)
                || "helmet_wj03_riot".equals(modelKey)
                || "helmet_k6_3".equals(modelKey)
                || modelKey.startsWith("gasmask_");
        model.renderToBuffer(
                poseStack,
                bufferSource.getBuffer(translucent
                        ? RenderType.entityTranslucent(texture)
                        : RenderType.entityCutoutNoCull(texture)),
                packedLight,
                overlayCoords
        );
        if (attachType == TacticalCurioRenderer.AttachType.HEAD) {
            boolean hasVisor = com.taczbastion.item.HelmetStorage.hasVisor(stack);
            boolean visorDown = hasVisor && com.taczbastion.item.HelmetStorage.isVisorDown(stack);
            ItemStack visorMod = com.taczbastion.item.HelmetStorage.getModule(stack, com.taczbastion.item.HelmetStorage.SLOT_VISOR);
            String visorKey = visorMod.getItem() instanceof com.taczbastion.item.HelmetModuleItem hm ? hm.getModelKey() : "";
            ArmorDecalRenderer.renderHelmetDecals(
                    poseStack, bufferSource, packedLight, overlayCoords,
                    PlateCarrierStorage.getHitDecals(stack),
                    hasVisor,
                    visorDown,
                    modelKey,
                    visorKey
            );
            boolean isLocalPlayer = entity == Minecraft.getInstance().player;
            boolean anyLight = com.taczbastion.item.HelmetStorage.isRailTaskLightPowered(stack, false)
                    || com.taczbastion.item.HelmetStorage.isRailTaskLightPowered(stack, true);
            float maxBeamLen = anyLight ? HelmetModuleRenderer.computeMaxBeamLength(entity) : 0.0F;
            HelmetModuleRenderer.renderHelmetModules(
                    poseStack, bufferSource, packedLight, overlayCoords, stack, isLocalPlayer, true, maxBeamLen, entity.getId()
            );
        } else if (attachType == TacticalCurioRenderer.AttachType.BODY) {
            boolean hasFront = PlateCarrierStorage.hasPlate(stack, PlateCarrierStorage.SLOT_FRONT);
            ArmorDecalRenderer.renderTorsoDecals(
                    poseStack, bufferSource, packedLight, overlayCoords,
                    PlateCarrierStorage.getCarrierCombinedDecals(stack),
                    hasFront,
                    PlateCarrierStorage.hasPlate(stack, PlateCarrierStorage.SLOT_BACK),
                    PlateCarrierStorage.getCarrierPouchFillMask(stack) != 0
            );
            FlagPatchRenderer.renderChestFlagPatch(
                    poseStack, bufferSource, packedLight, overlayCoords,
                    modelKey, stack, hasFront
            );
            ModularModuleRenderer.renderCarrierModules(
                    poseStack, bufferSource, packedLight, overlayCoords,
                    stack, humanoid
            );
        } else if (attachType == TacticalCurioRenderer.AttachType.CHEST_RIG) {
            FlagPatchRenderer.renderChestRigFlagPatch(
                    poseStack, bufferSource, packedLight, overlayCoords,
                    modelKey, stack
            );
        }
        poseStack.popPose();
    }
}
