package com.taczbastion.client.renderer;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.api.BastionApi;
import com.taczbastion.api.ChestRigOverlayProfile;
import com.taczbastion.client.model.ArmorModelPoseHelper;
import com.taczbastion.client.model.BallisticDummyModel;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.entity.BallisticDummyEntity;
import com.taczbastion.item.TacticalHelmetItem;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;

/**
 * 弹道测试人偶靶子渲染器：
 * 主体与穿戴的战术头盔、防弹衣、56 弹挂统一使用高精度 Bedrock 3D 模型，并随受击回弹骨骼同步晃动。
 */
public class BallisticDummyRenderer extends LivingEntityRenderer<BallisticDummyEntity, BallisticDummyModel> {
    public BallisticDummyRenderer(EntityRendererProvider.Context context) {
        super(context, new BallisticDummyModel(context.bakeLayer(BallisticDummyModel.LAYER_LOCATION)), 0.35F);
        this.addLayer(new LinkedEmissiveLayer(this));
        this.addLayer(new DummyGearLayer(this));
    }

    @Override
    public ResourceLocation getTextureLocation(BallisticDummyEntity entity) {
        return BedrockModelManager.INSTANCE.getTexture(
                entity.isLinkedMode() ? "linked_ballistic_dummy" : "ballistic_dummy"
        );
    }

    @Override
    protected boolean shouldShowName(BallisticDummyEntity entity) {
        return entity.hasCustomName() || entity.isLinkedMode();
    }

    @Override
    protected void renderNameTag(BallisticDummyEntity entity, net.minecraft.network.chat.Component displayName,
                                 PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        if (entity.isLinkedMode() && !entity.hasCustomName()) {
            String target = entity.getLinkedTargetName();
            net.minecraft.network.chat.Component label = (target != null && !target.isEmpty())
                    ? net.minecraft.network.chat.Component.translatable("entity.tacz_bnb.linked_dummy.tag_bound", target)
                            .withStyle(net.minecraft.ChatFormatting.AQUA)
                    : net.minecraft.network.chat.Component.translatable("entity.tacz_bnb.linked_dummy.tag_unbound")
                            .withStyle(net.minecraft.ChatFormatting.YELLOW);
            super.renderNameTag(entity, label, poseStack, bufferSource, packedLight);
            return;
        }
        super.renderNameTag(entity, displayName, poseStack, bufferSource, packedLight);
    }

    @Override
    protected void scale(BallisticDummyEntity entity, PoseStack poseStack, float partialTickTime) {
        poseStack.scale(0.95F, 0.95F, 0.95F);
    }

    /**
     * 在靶子上叠加渲染已装备的 3D 头盔、携板背心/防弹衣和 56 式弹挂
     */
    private static final class DummyGearLayer extends RenderLayer<BallisticDummyEntity, BallisticDummyModel> {
        private DummyGearLayer(BallisticDummyRenderer renderer) {
            super(renderer);
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                           BallisticDummyEntity entity, float limbSwing, float limbSwingAmount,
                           float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
            String carrierKey = entity.getEquippedCarrierModelKey();
            boolean hasCarrier = carrierKey != null && !carrierKey.isEmpty();
            boolean hasRig = entity.hasEquippedRig();
            boolean hasHelmet = entity.hasEquippedHelmet();
            if (!hasCarrier && !hasRig && !hasHelmet) {
                return;
            }

            BallisticDummyModel parentModel = this.getParentModel();
            int overlayCoords = LivingEntityRenderer.getOverlayCoords(entity, 0.0F);

            poseStack.pushPose();
            // 还原到正立 Bedrock 坐标系，使枢轴与 ballistic_dummy.geo.json 完全重合
            poseStack.translate(0.0F, 1.501F, 0.0F);
            poseStack.scale(-1.0F, -1.0F, 1.0F);

            // 跟随上半身阻尼回弹骨骼（pivot Y = 13px）
            poseStack.translate(0.0F, 13.0F / 16.0F, 0.0F);
            poseStack.mulPose(new Quaternionf().rotateZYX(parentModel.getUpperZRot(), 0.0F, -parentModel.getUpperXRot()));

            if (hasCarrier) {
                renderGearModel(poseStack, bufferSource, packedLight, overlayCoords, carrierKey, entity);
                ArmorDecalRenderer.renderTorsoDecals(
                        poseStack, bufferSource, packedLight, overlayCoords,
                        entity.getVisualCarrierDecals(),
                        entity.hasVisualFrontPlate(),
                        entity.hasVisualBackPlate(),
                        entity.getVisualCarrierPouchMask() != 0
                );
                FlagPatchRenderer.renderChestFlagPatchByKey(
                        poseStack, bufferSource, packedLight, overlayCoords,
                        carrierKey,
                        entity.getVisualFlagPatchKey(),
                        entity.hasVisualFrontPlate()
                );
                ModularModuleRenderer.renderModulesByKeys(
                        poseStack, bufferSource, packedLight, overlayCoords,
                        entity.getVisualLeftShoulderKey(),
                        entity.getVisualRightShoulderKey(),
                        entity.getVisualGroinKey(),
                        null
                );
            }

            if (hasRig) {
                poseStack.pushPose();
                if (hasCarrier) {
                    ChestRigOverlayProfile profile = BastionApi.getChestRigOverlayProfileByKey(carrierKey);
                    ArmorModelPoseHelper.applyChestRigOverlayTransform(
                            poseStack,
                            profile,
                            entity.hasVisualFrontPlate(),
                            entity.hasVisualBackPlate(),
                            entity.getVisualCarrierPouchMask() != 0
                    );
                }
                renderGearModel(poseStack, bufferSource, packedLight, overlayCoords, "type_56_chest_rig", entity);
                poseStack.popPose();
            }

            if (hasHelmet) {
                // 跟随头部骨骼（pivot Y = 26px，相对上半身 +13px）
                poseStack.translate(0.0F, 13.0F / 16.0F, 0.0F);
                poseStack.mulPose(new Quaternionf().rotateZYX(parentModel.getHeadZRot(), 0.0F, -parentModel.getHeadXRot()));
                ItemStack helmetStack = entity.getVisualHelmetStack();
                String helmetKey = helmetStack.getItem() instanceof TacticalHelmetItem th
                        ? th.getModelKey()
                        : "ops_core_fast_mt";
                renderGearModel(poseStack, bufferSource, packedLight, overlayCoords, helmetKey, entity);
                if (!helmetStack.isEmpty()) {
                    boolean anyLight = com.taczbastion.item.HelmetStorage.isRailTaskLightPowered(helmetStack, false)
                            || com.taczbastion.item.HelmetStorage.isRailTaskLightPowered(helmetStack, true);
                    float maxBeamLen = anyLight ? HelmetModuleRenderer.computeMaxBeamLength(entity) : 0.0F;
                    HelmetModuleRenderer.renderHelmetModules(
                            poseStack, bufferSource, packedLight, overlayCoords, helmetStack, false, true, maxBeamLen, entity.getId()
                    );
                }
                boolean hasVisor = !helmetStack.isEmpty() && com.taczbastion.item.HelmetStorage.hasVisor(helmetStack);
                boolean visorDown = hasVisor && com.taczbastion.item.HelmetStorage.isVisorDown(helmetStack);
                ItemStack visorMod = helmetStack.isEmpty() ? ItemStack.EMPTY
                        : com.taczbastion.item.HelmetStorage.getModule(helmetStack, com.taczbastion.item.HelmetStorage.SLOT_VISOR);
                String visorKey = visorMod.getItem() instanceof com.taczbastion.item.HelmetModuleItem hm ? hm.getModelKey() : "";
                ArmorDecalRenderer.renderHelmetDecals(
                        poseStack, bufferSource, packedLight, overlayCoords,
                        entity.getVisualHelmetDecals(),
                        hasVisor,
                        visorDown,
                        helmetKey,
                        visorKey
                );
            }

            poseStack.popPose();
        }

        private static void renderGearModel(PoseStack poseStack, MultiBufferSource bufferSource,
                                            int packedLight, int overlayCoords, String key, BallisticDummyEntity entity) {
            BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(key);
            if (model == null) {
                return;
            }
            ArmorModelPoseHelper.applyForDummy(model, key, entity);
            ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(key);
            boolean translucent = "helmet_zsh1_2m".equals(key)
                    || "helmet_wj03_riot".equals(key)
                    || "helmet_k6_3".equals(key)
                    || key.startsWith("gasmask_");
            model.renderToBuffer(
                    poseStack,
                    bufferSource.getBuffer(translucent
                            ? RenderType.entityTranslucent(texture)
                            : RenderType.entityCutoutNoCull(texture)),
                    packedLight,
                    overlayCoords
            );
        }
    }

    /**
     * 痛感链接人偶自发光层（眼部传感器、胸口核心、底座 LED、天线信标）
     */
    private static final class LinkedEmissiveLayer extends RenderLayer<BallisticDummyEntity, BallisticDummyModel> {
        private static final ResourceLocation TEX_EMISSIVE =
                ResourceLocation.fromNamespaceAndPath("tacz_bnb", "textures/model/linked_ballistic_dummy_e.png");

        private LinkedEmissiveLayer(BallisticDummyRenderer renderer) {
            super(renderer);
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                           BallisticDummyEntity entity, float limbSwing, float limbSwingAmount,
                           float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
            if (!entity.isLinkedMode()) {
                return;
            }
            this.getParentModel().renderToBuffer(
                    poseStack,
                    bufferSource.getBuffer(RenderType.eyes(TEX_EMISSIVE)),
                    0xF000F0,
                    OverlayTexture.NO_OVERLAY,
                    1.0F, 1.0F, 1.0F, 1.0F
            );
        }
    }
}
