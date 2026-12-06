package com.taczbastion.client.renderer;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.client.NvgClientHandler;
import com.taczbastion.client.TaskLightSpotlightRenderer;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.client.model.HelmetMountProfile;
import com.taczbastion.item.FlagPatchItem;
import com.taczbastion.item.HelmetModuleItem;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/**
 * 头盔模块化外挂配件渲染器：
 * 在玩家穿戴、假人展示、物品栏图标与 3D 改装界面中同步渲染已装配的 NVG/护目镜、阅读灯、通讯耳机、频闪/配重包、面罩及魔术贴章。
 */
public final class HelmetModuleRenderer {
    public static final String TAG_PREVIEW_ACTIVE = "BastionPreviewActive";
    public static final String TAG_PREVIEW_MODE = "BastionPreviewMode";
    private static final Set<String> WARNED_MISSING_RIGHT = new HashSet<>();

    private HelmetModuleRenderer() {
    }

    public static ItemStack makePreviewStack(ItemStack base, boolean active, int mode) {
        ItemStack copy = base.copy();
        copy.getOrCreateTag().putBoolean(TAG_PREVIEW_ACTIVE, active);
        copy.getOrCreateTag().putInt(TAG_PREVIEW_MODE, mode);
        if (copy.getItem() instanceof TacticalHelmetItem th && th.hasBuiltInVisor()) {
            HelmetStorage.setVisorDown(copy, active);
        }
        return copy;
    }

    public static void applyPreviewPose(BedrockModel model, String modelKey, ItemStack stack) {
        if (model == null || stack.isEmpty() || !stack.hasTag() || !stack.getTag().contains(TAG_PREVIEW_ACTIVE)) {
            return;
        }
        if (modelKey.contains("nvg")) {
            BedrockBone flipBone = model.getBone("nvg_flip");
            if (flipBone != null) {
                boolean active = stack.getTag().getBoolean(TAG_PREVIEW_ACTIVE);
                // 轮盘独立预览无头盔遮挡，关闭态翻折 58° 即可清晰展现“L4G24 支架 + 向上收起”姿态而不飞出格框
                float deg = active ? 0.0F : 58.0F;
                if (Math.abs(deg) < 0.01F) {
                    flipBone.rotation.identity();
                } else {
                    flipBone.rotation.identity().rotateX((float) Math.toRadians(deg));
                }
            }
        } else if ("helmet_mod_goggles_tactical".equals(modelKey)) {
            BedrockBone gogglesBone = model.getBone("goggles_flip");
            if (gogglesBone != null) {
                boolean down = stack.getTag().getBoolean(TAG_PREVIEW_ACTIVE);
                if (down) {
                    gogglesBone.rotation.identity();
                } else {
                    gogglesBone.rotation.identity().rotateX((float) Math.toRadians(34.0F));
                }
            }
        } else if (isVisorModelKey(modelKey)) {
            BedrockBone visorBone = model.getBone("visor_flip");
            if (visorBone != null) {
                boolean down = stack.getTag().getBoolean(TAG_PREVIEW_ACTIVE);
                if (down) {
                    visorBone.rotation.identity();
                } else {
                    visorBone.rotation.identity().rotateX((float) Math.toRadians(44.0F));
                }
            }
        }
    }

    public static void resetPreviewPose(BedrockModel model, String modelKey) {
        if (model != null && modelKey.contains("nvg")) {
            BedrockBone flipBone = model.getBone("nvg_flip");
            if (flipBone != null) {
                flipBone.rotation.identity();
            }
        } else if (model != null && "helmet_mod_goggles_tactical".equals(modelKey)) {
            BedrockBone gogglesBone = model.getBone("goggles_flip");
            if (gogglesBone != null) {
                gogglesBone.rotation.identity();
            }
        } else if (model != null && isVisorModelKey(modelKey)) {
            BedrockBone visorBone = model.getBone("visor_flip");
            if (visorBone != null) {
                visorBone.rotation.identity();
            }
        }
    }

    private static boolean isVisorModelKey(String modelKey) {
        return modelKey != null && modelKey.startsWith("helmet_mod_visor_");
    }

    public static void renderPreviewEmissive(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            String modelKey,
            ItemStack stack,
            int overlayCoords
    ) {
        if (stack.isEmpty() || !stack.hasTag() || !stack.getTag().contains(TAG_PREVIEW_ACTIVE)) {
            return;
        }
        boolean active = stack.getTag().getBoolean(TAG_PREVIEW_ACTIVE);
        int mode = stack.getTag().getInt(TAG_PREVIEW_MODE);
        if (isTaskLightKey(modelKey) && active) {
            boolean whiteOn = mode == HelmetStorage.TASK_LIGHT_MODE_WHITE || mode == HelmetStorage.TASK_LIGHT_MODE_BOTH;
            boolean redOn = mode == HelmetStorage.TASK_LIGHT_MODE_RED || mode == HelmetStorage.TASK_LIGHT_MODE_BOTH;
            String baseKey = stripRightSuffix(modelKey);
            BedrockModel lightModel = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
            if (lightModel != null) {
                if (whiteOn) {
                    ResourceLocation whiteTex = ResourceLocation.fromNamespaceAndPath(
                            TaczBastionMod.MODID, "textures/model/" + baseKey + "_white_e.png");
                    lightModel.renderToBuffer(poseStack, bufferSource.getBuffer(RenderType.eyes(whiteTex)), 0xF000F0, overlayCoords);
                }
                if (redOn) {
                    ResourceLocation redTex = ResourceLocation.fromNamespaceAndPath(
                            TaczBastionMod.MODID, "textures/model/" + baseKey + "_red_e.png");
                    lightModel.renderToBuffer(poseStack, bufferSource.getBuffer(RenderType.eyes(redTex)), 0xF000F0, overlayCoords);
                }
            }
        } else if (isCameraKey(modelKey) && active) {
            String baseKey = stripRightSuffix(modelKey);
            BedrockModel camModel = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
            if (camModel != null) {
                ResourceLocation ledTex = ResourceLocation.fromNamespaceAndPath(
                        TaczBastionMod.MODID, "textures/model/" + baseKey + "_e.png");
                camModel.renderToBuffer(poseStack, bufferSource.getBuffer(RenderType.eyes(ledTex)), 0xF000F0, overlayCoords);
            }
        } else if (isStrobeModelKey(modelKey) && mode != HelmetStorage.IR_STROBE_MODE_OFF) {
            boolean isGreen = (mode == HelmetStorage.IR_STROBE_MODE_GREEN);
            ResourceLocation emissiveTex = ResourceLocation.fromNamespaceAndPath(
                    TaczBastionMod.MODID,
                    isGreen ? "textures/model/" + modelKey + "_green_e.png"
                            : "textures/model/" + modelKey + "_ir_e.png"
            );
            BedrockModel strobeModel = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
            if (strobeModel != null) {
                // 轮盘预览中：IR 档用深红偏紫高对比指示，可见绿光档直接点亮绿色 LED 窗与穹顶
                VertexConsumer vc = new TintedScaledConsumer(
                        bufferSource.getBuffer(RenderType.eyes(emissiveTex)),
                        isGreen ? 0.38F : 0.85F,
                        isGreen ? 1.00F : 0.28F,
                        isGreen ? 0.50F : 0.95F
                );
                strobeModel.renderToBuffer(poseStack, vc, 0xF000F0, overlayCoords);
            }
        } else if (modelKey.startsWith("helmet_mod_headset_") && active) {
            BedrockModel headsetModel = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
            if (headsetModel != null) {
                ResourceLocation ledTex = ResourceLocation.fromNamespaceAndPath(
                        TaczBastionMod.MODID, "textures/model/" + modelKey + "_e.png");
                headsetModel.renderToBuffer(poseStack, bufferSource.getBuffer(RenderType.eyes(ledTex)), 0xF000F0, overlayCoords);
            }
        } else if (isPoweredCounterweightKey(modelKey)) {
            int cwMode = mode >= 0 ? mode : (active ? HelmetStorage.COUNTERWEIGHT_MODE_BOOST : HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF);
            boolean hasCutoffTex = modelKey.startsWith("helmet_mod_cw_");
            if (cwMode == HelmetStorage.COUNTERWEIGHT_MODE_BOOST
                    || cwMode == HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED
                    || (hasCutoffTex && cwMode == HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF)) {
                BedrockModel cwModel = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
                if (cwModel != null) {
                    String texPath = cwMode == HelmetStorage.COUNTERWEIGHT_MODE_BOOST
                            ? "textures/model/" + modelKey + "_e.png"
                            : (cwMode == HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED
                                    ? "textures/model/" + modelKey + "_standby_e.png"
                                    : "textures/model/" + modelKey + "_cutoff_e.png");
                    ResourceLocation ledTex = ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, texPath);
                    cwModel.renderToBuffer(poseStack, bufferSource.getBuffer(RenderType.eyes(ledTex)), 0xF000F0, overlayCoords);
                }
            }
        }
    }

    public static void renderHelmetModules(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            ItemStack helmetStack
    ) {
        renderHelmetModules(poseStack, bufferSource, packedLight, overlayCoords, helmetStack, false, false, 3.5F);
    }

    public static float computeMaxBeamLength(LivingEntity entity) {
        if (entity == null || entity.level() == null) {
            return 18.0F;
        }
        Vec3 eye = entity.getEyePosition();
        Vec3 look = Vec3.directionFromRotation(entity.getXRot() + 7.0F, entity.getViewYRot(1.0F));
        Vec3 end = eye.add(look.scale(18.0D));
        BlockHitResult hit = entity.level().clip(new ClipContext(
                eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return Math.max(1.0F, (float) hit.getLocation().distanceTo(eye) + 0.35F);
        }
        return 18.0F;
    }

    public static void renderHelmetModules(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            ItemStack helmetStack,
            boolean animateLocalFlip,
            boolean renderVolumetricEffects,
            float maxBeamLen
    ) {
        renderHelmetModules(poseStack, bufferSource, packedLight, overlayCoords, helmetStack,
                animateLocalFlip, renderVolumetricEffects, maxBeamLen, -1);
    }

    public static void renderHelmetModules(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            ItemStack helmetStack,
            boolean animateLocalFlip,
            boolean renderVolumetricEffects,
            float maxBeamLen,
            int entityId
    ) {
        if (helmetStack.isEmpty()) {
            return;
        }
        int[] moduleSlots = {
                HelmetStorage.SLOT_NVG,
                HelmetStorage.SLOT_LEFT_RAIL,
                HelmetStorage.SLOT_HEADSET,
                HelmetStorage.SLOT_TOP_STROBE,
                HelmetStorage.SLOT_COUNTERWEIGHT,
                HelmetStorage.SLOT_VISOR
        };
        // 物理翻折位置不随头盔损毁自动弹起，仅电子发光/光束随头盔损毁或断电熄灭
        boolean nvgActive = HelmetStorage.isNvgActive(helmetStack) || HelmetStorage.isGogglesDown(helmetStack);
        boolean visorDown = HelmetStorage.isVisorDown(helmetStack);
        boolean leftLightActive = renderVolumetricEffects && HelmetStorage.isRailTaskLightPowered(helmetStack, false);
        int leftLightMode = HelmetStorage.getRailTaskLightMode(helmetStack, false);
        boolean rightLightActive = renderVolumetricEffects && HelmetStorage.isRailTaskLightPowered(helmetStack, true);
        int rightLightMode = HelmetStorage.getRailTaskLightMode(helmetStack, true);
        int irStrobeMode = (renderVolumetricEffects && HelmetStorage.isIrStrobePowered(helmetStack))
                ? HelmetStorage.getIrStrobeMode(helmetStack)
                : HelmetStorage.IR_STROBE_MODE_OFF;
        for (int slot : moduleSlots) {
            ItemStack modStack = HelmetStorage.getModule(helmetStack, slot);
            if (modStack.getItem() instanceof HelmetModuleItem modItem) {
                renderSingleModule(
                        poseStack,
                        bufferSource,
                        packedLight,
                        overlayCoords,
                        modItem.getModelKey(),
                        modItem.getModelKey(),
                        slot == HelmetStorage.SLOT_VISOR ? visorDown : nvgActive,
                        animateLocalFlip,
                        slot == HelmetStorage.SLOT_LEFT_RAIL && leftLightActive,
                        leftLightMode,
                        maxBeamLen,
                        entityId
                );
                if (slot == HelmetStorage.SLOT_TOP_STROBE
                        && irStrobeMode != HelmetStorage.IR_STROBE_MODE_OFF
                        && isStrobeModelKey(modItem.getModelKey())) {
                    boolean auxBoost = HelmetStorage.isAuxPowerActive(helmetStack);
                    renderIrStrobePulse(poseStack, bufferSource, overlayCoords, modItem.getModelKey(), irStrobeMode, auxBoost, entityId);
                } else if (slot == HelmetStorage.SLOT_HEADSET
                        && HelmetStorage.isHeadsetPowered(helmetStack)
                        && modItem.getModelKey().startsWith("helmet_mod_headset_")) {
                    String headsetKey = modItem.getModelKey();
                    BedrockModel headsetModel = BedrockModelManager.INSTANCE.getSharedModel(headsetKey);
                    if (headsetModel != null) {
                        ResourceLocation ledTex = ResourceLocation.fromNamespaceAndPath(
                                TaczBastionMod.MODID, "textures/model/" + headsetKey + "_e.png");
                        headsetModel.renderToBuffer(poseStack, bufferSource.getBuffer(RenderType.eyes(ledTex)), 0xF000F0, overlayCoords);
                    }
                } else if ((slot == HelmetStorage.SLOT_LEFT_RAIL || slot == HelmetStorage.SLOT_RIGHT_RAIL)
                        && HelmetStorage.isCameraPowered(helmetStack)
                        && isCameraKey(modItem.getModelKey())) {
                    String camKey = modItem.getModelKey();
                    String geoKey = slot == HelmetStorage.SLOT_RIGHT_RAIL ? camKey + "_right" : camKey;
                    BedrockModel camModel = BedrockModelManager.INSTANCE.getSharedModel(geoKey);
                    if (camModel != null) {
                        ResourceLocation ledTex = ResourceLocation.fromNamespaceAndPath(
                                TaczBastionMod.MODID, "textures/model/" + camKey + "_e.png");
                        float pulse = 0.45F + 0.55F * (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() * 0.008));
                        VertexConsumer vc = new TintedScaledConsumer(
                                bufferSource.getBuffer(RenderType.eyes(ledTex)), pulse, pulse, pulse);
                        camModel.renderToBuffer(poseStack, vc, 0xF000F0, overlayCoords);
                    }
                } else if (slot == HelmetStorage.SLOT_COUNTERWEIGHT
                        && HelmetStorage.areElectronicsUsable(helmetStack)
                        && isPoweredCounterweightKey(modItem.getModelKey())) {
                    String cwKey = modItem.getModelKey();
                    int cwMode = HelmetStorage.getCounterweightMode(helmetStack);
                    boolean hasCharge = HelmetStorage.getBattery(modStack) > 0;
                    boolean hasCutoffTex = cwKey.startsWith("helmet_mod_cw_");
                    int renderMode = hasCharge ? cwMode : HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF;
                    if (renderMode == HelmetStorage.COUNTERWEIGHT_MODE_BOOST
                            || renderMode == HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED
                            || (hasCutoffTex && renderMode == HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF)) {
                        BedrockModel cwModel = BedrockModelManager.INSTANCE.getSharedModel(cwKey);
                        if (cwModel != null) {
                            String texPath = renderMode == HelmetStorage.COUNTERWEIGHT_MODE_BOOST
                                    ? "textures/model/" + cwKey + "_e.png"
                                    : (renderMode == HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED
                                            ? "textures/model/" + cwKey + "_standby_e.png"
                                            : "textures/model/" + cwKey + "_cutoff_e.png");
                            ResourceLocation ledTex = ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, texPath);
                            cwModel.renderToBuffer(poseStack, bufferSource.getBuffer(RenderType.eyes(ledTex)), 0xF000F0, overlayCoords);
                        }
                    }
                }
            }
        }
        ItemStack rightRailStack = HelmetStorage.getModule(helmetStack, HelmetStorage.SLOT_RIGHT_RAIL);
        if (rightRailStack.getItem() instanceof HelmetModuleItem rightModItem) {
            String key = rightModItem.getModelKey();
            String rightGeoKey = key + "_right";
            if (BedrockModelManager.INSTANCE.getSharedModel(rightGeoKey) != null) {
                renderSingleModule(poseStack, bufferSource, packedLight, overlayCoords, rightGeoKey, key, true, false,
                        rightLightActive, rightLightMode, maxBeamLen, entityId);
                if (HelmetStorage.isCameraPowered(helmetStack) && isCameraKey(key)) {
                    BedrockModel camModel = BedrockModelManager.INSTANCE.getSharedModel(rightGeoKey);
                    if (camModel != null) {
                        ResourceLocation ledTex = ResourceLocation.fromNamespaceAndPath(
                                TaczBastionMod.MODID, "textures/model/" + key + "_e.png");
                        float pulse = 0.45F + 0.55F * (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() * 0.008));
                        VertexConsumer vc = new TintedScaledConsumer(
                                bufferSource.getBuffer(RenderType.eyes(ledTex)), pulse, pulse, pulse);
                        camModel.renderToBuffer(poseStack, vc, 0xF000F0, overlayCoords);
                    }
                }
            } else {
                if (WARNED_MISSING_RIGHT.add(rightGeoKey)) {
                    TaczBastionMod.LOGGER.warn("Missing mirrored right-rail model {}, falling back to negative scale", rightGeoKey);
                }
                poseStack.pushPose();
                poseStack.scale(-1.0F, 1.0F, 1.0F);
                renderSingleModule(poseStack, bufferSource, packedLight, overlayCoords, key, key, true, false,
                        rightLightActive, rightLightMode, maxBeamLen, entityId);
                poseStack.popPose();
            }
        }
        ItemStack patchStack = HelmetStorage.getModule(helmetStack, HelmetStorage.SLOT_PATCH);
        if (patchStack.getItem() instanceof FlagPatchItem flagItem) {
            String helmetKey = helmetStack.getItem() instanceof TacticalHelmetItem th ? th.getModelKey() : "";
            renderSideFlagPatch(poseStack, bufferSource, packedLight, overlayCoords, helmetKey, flagItem.getFlagKey());
        }
    }

    private static void renderSingleModule(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            String modelKey,
            String textureKey,
            boolean nvgActive,
            boolean animateLocalFlip,
            boolean taskLightActive,
            int taskLightMode,
            float maxBeamLen,
            int entityId
    ) {
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }
        BedrockBone flipBone = modelKey.contains("nvg") ? model.getBone("nvg_flip") : null;
        if (flipBone != null) {
            // 仅本地玩家穿戴的头盔使用翻折插值动画；假人、他人与物品栏图标严格按各自 NBT 状态静态展示
            float deg = animateLocalFlip
                    ? NvgClientHandler.getNvgFlipAngleDeg(nvgActive)
                    : (nvgActive ? 0.0F : 102.0F);
            if (Math.abs(deg) < 0.01F) {
                flipBone.rotation.identity();
            } else {
                flipBone.rotation.identity().rotateX((float) Math.toRadians(deg));
            }
        }
        boolean isGoggles = "helmet_mod_goggles_tactical".equals(modelKey);
        BedrockBone gogglesBone = isGoggles ? model.getBone("goggles_flip") : null;
        boolean gogglesShiftDown = false;
        if (isGoggles) {
            if (gogglesBone != null) {
                if (nvgActive) {
                    gogglesBone.rotation.identity();
                } else {
                    gogglesBone.rotation.identity().rotateX((float) Math.toRadians(34.0F));
                }
            } else if (nvgActive) {
                poseStack.pushPose();
                poseStack.translate(0.0F, -2.10F / 16.0F, 0.25F / 16.0F);
                gogglesShiftDown = true;
            }
        }
        BedrockBone visorBone = isVisorModelKey(modelKey) ? model.getBone("visor_flip") : null;
        if (visorBone != null) {
            if (nvgActive) {
                visorBone.rotation.identity();
            } else {
                visorBone.rotation.identity().rotateX((float) Math.toRadians(52.0F));
            }
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(textureKey);
        RenderType renderType = (isVisorModelKey(modelKey) || isGoggles)
                ? RenderType.entityTranslucent(texture)
                : RenderType.entityCutoutNoCull(texture);
        model.renderToBuffer(
                poseStack,
                bufferSource.getBuffer(renderType),
                packedLight,
                overlayCoords
        );
        if (gogglesShiftDown) {
            poseStack.popPose();
        }
        if (gogglesBone != null) {
            gogglesBone.rotation.identity();
        }
        if (flipBone != null) {
            flipBone.rotation.identity();
        }
        if (visorBone != null) {
            visorBone.rotation.identity();
        }
        if (taskLightActive && isTaskLightKey(modelKey)) {
            boolean isRight = modelKey.endsWith("_right");
            String baseKey = stripRightSuffix(modelKey);
            TaskLightAnchor anchor = getTaskLightAnchor(baseKey);
            float lensX = (isRight ? -anchor.whiteX() : anchor.whiteX()) / 16.0F;
            float redX = (isRight ? -anchor.redX() : anchor.redX()) / 16.0F;
            boolean whiteOn = taskLightMode == HelmetStorage.TASK_LIGHT_MODE_WHITE || taskLightMode == HelmetStorage.TASK_LIGHT_MODE_BOTH;
            boolean redOn = taskLightMode == HelmetStorage.TASK_LIGHT_MODE_RED || taskLightMode == HelmetStorage.TASK_LIGHT_MODE_BOTH;
            renderTaskLightGlow(poseStack, bufferSource, overlayCoords, lensX, anchor.whiteY() / 16.0F, anchor.whiteZ() / 16.0F,
                    redX, anchor.redY() / 16.0F, anchor.redZ() / 16.0F, whiteOn, redOn, maxBeamLen, entityId);
        }
    }

    private static void renderSideFlagPatch(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            String helmetKey,
            String flagKey
    ) {
        HelmetMountProfile profile = HelmetMountProfile.get(helmetKey);
        float halfW = profile.patchHalfW() / 16.0F;
        float halfH = profile.patchHalfH() / 16.0F;
        ResourceLocation tex = ResourceLocation.fromNamespaceAndPath(
                TaczBastionMod.MODID, "textures/item/flag_patch_" + flagKey + ".png"
        );
        poseStack.pushPose();
        poseStack.translate(profile.patchX() / 16.0F, profile.patchY() / 16.0F, profile.patchZ() / 16.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(profile.patchYawDeg()));

        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(tex));

        vc.vertex(mat, -halfW, -halfH, 0.0F).color(255, 255, 255, 255)
                .uv(FlagPatchRenderer.PATCH_U0, FlagPatchRenderer.PATCH_V1)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(norm, 0.0F, 0.0F, -1.0F).endVertex();
        vc.vertex(mat, halfW, -halfH, 0.0F).color(255, 255, 255, 255)
                .uv(FlagPatchRenderer.PATCH_U1, FlagPatchRenderer.PATCH_V1)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(norm, 0.0F, 0.0F, -1.0F).endVertex();
        vc.vertex(mat, halfW, halfH, 0.0F).color(255, 255, 255, 255)
                .uv(FlagPatchRenderer.PATCH_U1, FlagPatchRenderer.PATCH_V0)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(norm, 0.0F, 0.0F, -1.0F).endVertex();
        vc.vertex(mat, -halfW, halfH, 0.0F).color(255, 255, 255, 255)
                .uv(FlagPatchRenderer.PATCH_U0, FlagPatchRenderer.PATCH_V0)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(norm, 0.0F, 0.0F, -1.0F).endVertex();
        poseStack.popPose();
    }

    private record TaskLightAnchor(float whiteX, float whiteY, float whiteZ, float redX, float redY, float redZ) {
    }

    private static boolean isTaskLightKey(String modelKey) {
        String base = stripRightSuffix(modelKey);
        com.taczbastion.item.HelmetModuleSpec spec = com.taczbastion.item.HelmetModuleSpec.of(base);
        return spec != null && spec.category() == com.taczbastion.item.HelmetModuleSpec.Category.TASK_LIGHT;
    }

    private static boolean isCameraKey(String modelKey) {
        String base = stripRightSuffix(modelKey);
        com.taczbastion.item.HelmetModuleSpec spec = com.taczbastion.item.HelmetModuleSpec.of(base);
        return spec != null && spec.category() == com.taczbastion.item.HelmetModuleSpec.Category.CAMERA;
    }

    private static String stripRightSuffix(String modelKey) {
        return modelKey.endsWith("_right") ? modelKey.substring(0, modelKey.length() - 6) : modelKey;
    }

    private static TaskLightAnchor getTaskLightAnchor(String baseKey) {
        return switch (baseKey) {
            case "helmet_mod_light_hl1" -> new TaskLightAnchor(5.68F, 5.88F, -3.32F, 5.38F, 5.52F, -3.31F);
            case "helmet_mod_light_charge" -> new TaskLightAnchor(5.26F, 5.34F, -3.80F, 4.94F, 5.28F, -3.79F);
            case "helmet_mod_light_switch" -> new TaskLightAnchor(4.98F, 5.52F, -3.22F, 4.98F, 5.36F, -3.21F);
            case "helmet_mod_light_x300v" -> new TaskLightAnchor(5.50F, 5.85F, -4.00F, 5.50F, 6.30F, -2.95F);
            case "helmet_mod_light_luch_m" -> new TaskLightAnchor(5.13F, 5.57F, -3.44F, 5.12F, 5.36F, -3.43F);
            case "helmet_mod_light_6e2" -> new TaskLightAnchor(5.61F, 6.03F, -3.49F, 5.36F, 5.58F, -3.42F);
            case "helmet_mod_light_klesh_1s" -> new TaskLightAnchor(5.61F, 5.91F, -3.58F, 5.40F, 5.51F, -3.55F);
            case "helmet_mod_light_armytek" -> new TaskLightAnchor(5.58F, 5.92F, -3.88F, 5.58F, 5.47F, -3.86F);
            case "helmet_mod_light_klesh_2p" -> new TaskLightAnchor(5.67F, 5.90F, -4.07F, 5.65F, 6.55F, -3.29F);
            case "helmet_mod_light_cn_ut31" -> new TaskLightAnchor(5.37F, 5.97F, -2.78F, 5.37F, 5.67F, -2.78F);
            case "helmet_mod_light_cn_rstar" -> new TaskLightAnchor(5.43F, 5.86F, -4.28F, 5.43F, 5.58F, -4.28F);
            case "helmet_mod_light_cn_swat_t17" -> new TaskLightAnchor(5.63F, 5.82F, -3.82F, 5.63F, 5.34F, -3.74F);
            case "helmet_mod_light_cn_ta30c" -> new TaskLightAnchor(5.63F, 5.80F, -4.14F, 5.63F, 5.27F, -3.88F);
            case "helmet_mod_light_cn_fenix_tk20" -> new TaskLightAnchor(5.64F, 5.80F, -4.78F, 6.16F, 5.72F, -4.32F);
            default -> new TaskLightAnchor(5.40F, 5.74F, -3.56F, 5.07F, 5.53F, -3.65F);
        };
    }

    private static void renderTaskLightGlow(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int overlayCoords,
            float xOffset,
            float yOffset,
            float zOffset,
            float redXOffset,
            float redYOffset,
            float redZOffset,
            boolean whiteOn,
            boolean redOn,
            float maxBeamLen,
            int entityId
    ) {
        ResourceLocation haloTex = ResourceLocation.fromNamespaceAndPath(
                TaczBastionMod.MODID, "textures/effect/task_light_halo.png");

        VertexConsumer haloVc = bufferSource.getBuffer(RenderType.eyes(haloTex));

        if (redOn) {
            poseStack.pushPose();
            poseStack.translate(redXOffset, redYOffset, redZOffset);
            PoseStack.Pose redPose = poseStack.last();
            Matrix4f redMat = redPose.pose();
            Matrix3f redNorm = redPose.normal();
            if (!whiteOn) {
                TaskLightSpotlightRenderer.registerRenderedModelBeam(entityId, redMat, true, maxBeamLen);
            }
            BillboardBasis redBasis = computeBillboardBasis(redMat);
            Vector3f redCenter = new Vector3f(0.0F, 0.0F, -0.008F);

            float redFwd = Math.max(0.0F, -redBasis.camDir().z);
            drawBillboardHalo(haloVc, redMat, redNorm, overlayCoords, redCenter, redBasis.right(), redBasis.up(), redBasis.camDir(),
                    (0.30F + 0.55F * redFwd * redFwd) / 16.0F, 225, 255, 42, 32);
            if (redFwd > 0.12F) {
                drawBillboardHalo(haloVc, redMat, redNorm, overlayCoords, redCenter, redBasis.right(), redBasis.up(), redBasis.camDir(),
                        (0.65F + 1.80F * redFwd * redFwd) / 16.0F, Math.round(180.0F * redFwd), 255, 42, 32);
            }
            poseStack.popPose();
        }

        if (!whiteOn) {
            return;
        }

        poseStack.pushPose();
        poseStack.translate(xOffset, yOffset, zOffset);
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();
        TaskLightSpotlightRenderer.registerRenderedModelBeam(entityId, mat, false, maxBeamLen);

        // 计算灯口局部坐标系中的摄像机位置，使圆形光晕在任何角度都自动正对玩家视线
        BillboardBasis basis = computeBillboardBasis(mat);

        // 0) 主灯杯内发光镜片贴片（严格贴合 0.44×0.44 主灯杯端面，侧面不浮出“光球”）
        Vector3f lensRight = new Vector3f(1.0F, 0.0F, 0.0F);
        Vector3f lensUp = new Vector3f(0.0F, 1.0F, 0.0F);
        Vector3f lensFwd = new Vector3f(0.0F, 0.0F, -1.0F);
        drawBillboardHalo(haloVc, mat, norm, overlayCoords, new Vector3f(0.0F, 0.0F, -0.004F),
                lensRight, lensUp, lensFwd, 0.48F / 16.0F, 255, 255, 248, 232);
        drawBillboardHalo(haloVc, mat, norm, overlayCoords, new Vector3f(0.0F, 0.0F, -0.005F),
                lensRight, lensUp, lensFwd, 0.36F / 16.0F, 255, 255, 248, 232);

        // 1) 前向光学眩光：90° 侧面完全收掉浮空光球，仅从前向视角（forwardDot > 0.10）随角度渐强
        float forwardDot = Math.max(0.0F, -basis.camDir().z);
        if (forwardDot > 0.10F) {
            Vector3f haloCenter = new Vector3f(0.0F, 0.0F, -0.008F);

            float haloR = (0.45F + 2.45F * forwardDot * forwardDot) / 16.0F;
            int haloAlpha = Math.round(240.0F * Math.min(1.0F, (forwardDot - 0.10F) / 0.45F));
            drawBillboardHalo(haloVc, mat, norm, overlayCoords, haloCenter, basis.right(), basis.up(), basis.camDir(), haloR, haloAlpha, 255, 248, 232);

            if (forwardDot > 0.18F) {
                float glareR = (2.20F + 7.30F * (float) Math.pow(forwardDot, 2.0)) / 16.0F;
                int glareAlpha = Math.round(205.0F * Math.min(1.0F, (float) Math.pow(forwardDot, 1.4)));
                drawBillboardHalo(haloVc, mat, norm, overlayCoords, haloCenter, basis.right(), basis.up(), basis.camDir(), glareR, glareAlpha, 255, 248, 232);
            }
            if (forwardDot > 0.35F) {
                float washR = (4.20F + 9.30F * (float) Math.pow(forwardDot, 2.2)) / 16.0F;
                int washAlpha = Math.round(115.0F * (float) Math.pow(forwardDot, 1.8));
                drawBillboardHalo(haloVc, mat, norm, overlayCoords, haloCenter, basis.right(), basis.up(), basis.camDir(), washR, washAlpha, 255, 248, 232);
            }
        }

        poseStack.popPose();
    }

    private record BillboardBasis(Vector3f camDir, Vector3f right, Vector3f up, float camDist) {
    }

    private static BillboardBasis computeBillboardBasis(Matrix4f mat) {
        Vector3f camLocal = new Matrix4f(mat).invert().transformPosition(new Vector3f(0.0F, 0.0F, 0.0F));
        float camDist = camLocal.length();
        Vector3f camDir = camDist > 1.0e-3F
                ? new Vector3f(camLocal).div(camDist)
                : new Vector3f(0.0F, 0.0F, -1.0F);
        Vector3f upRef = Math.abs(camDir.y) > 0.95F ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(0.0F, 1.0F, 0.0F);
        Vector3f right = new Vector3f(upRef).cross(camDir).normalize();
        Vector3f up = new Vector3f(camDir).cross(right).normalize();
        return new BillboardBasis(camDir, right, up, camDist);
    }

    private static void drawBillboardHalo(
            VertexConsumer vc,
            Matrix4f mat,
            Matrix3f norm,
            int overlayCoords,
            Vector3f center,
            Vector3f bbRight,
            Vector3f bbUp,
            Vector3f camDir,
            float radius,
            int alpha,
            int baseR,
            int baseG,
            int baseB
    ) {
        Vector3f p0 = new Vector3f(center).add(new Vector3f(bbRight).mul(-radius)).add(new Vector3f(bbUp).mul(radius));
        Vector3f p1 = new Vector3f(center).add(new Vector3f(bbRight).mul(radius)).add(new Vector3f(bbUp).mul(radius));
        Vector3f p2 = new Vector3f(center).add(new Vector3f(bbRight).mul(radius)).add(new Vector3f(bbUp).mul(-radius));
        Vector3f p3 = new Vector3f(center).add(new Vector3f(bbRight).mul(-radius)).add(new Vector3f(bbUp).mul(-radius));

        float k = Math.max(0.0F, Math.min(1.0F, alpha / 255.0F));
        int cr = Math.round(baseR * k);
        int cg = Math.round(baseG * k);
        int cb = Math.round(baseB * k);
        vc.vertex(mat, p0.x, p0.y, p0.z).color(cr, cg, cb, 255)
                .uv(0.0F, 0.0F).overlayCoords(overlayCoords).uv2(0xF000F0).normal(norm, camDir.x, camDir.y, camDir.z).endVertex();
        vc.vertex(mat, p3.x, p3.y, p3.z).color(cr, cg, cb, 255)
                .uv(0.0F, 1.0F).overlayCoords(overlayCoords).uv2(0xF000F0).normal(norm, camDir.x, camDir.y, camDir.z).endVertex();
        vc.vertex(mat, p2.x, p2.y, p2.z).color(cr, cg, cb, 255)
                .uv(1.0F, 1.0F).overlayCoords(overlayCoords).uv2(0xF000F0).normal(norm, camDir.x, camDir.y, camDir.z).endVertex();
        vc.vertex(mat, p1.x, p1.y, p1.z).color(cr, cg, cb, 255)
                .uv(1.0F, 0.0F).overlayCoords(overlayCoords).uv2(0xF000F0).normal(norm, camDir.x, camDir.y, camDir.z).endVertex();
    }

    /**
     * 渲染头顶 Hel-Star 6 IR 频闪信标的双闪脉冲：
     * - IR 隐蔽模式：肉眼几乎不可见（仅极微弱暗紫反光），在本地玩家开启夜视仪时呈现极醒目的过曝闪烁信标；
     * - 可见绿光模式：肉眼与夜视仪下均呈现战术绿光双闪脉冲，用于集结识别与测试。
     */
    private static boolean isStrobeModelKey(String modelKey) {
        com.taczbastion.item.HelmetModuleSpec spec = com.taczbastion.item.HelmetModuleSpec.of(modelKey);
        return spec != null && spec.category() == com.taczbastion.item.HelmetModuleSpec.Category.IR_STROBE;
    }

    private static boolean isPoweredCounterweightKey(String modelKey) {
        com.taczbastion.item.HelmetModuleSpec spec = com.taczbastion.item.HelmetModuleSpec.of(modelKey);
        return spec != null
                && spec.category() == com.taczbastion.item.HelmetModuleSpec.Category.COUNTERWEIGHT
                && spec.hasBattery();
    }

    private static void renderIrStrobePulse(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int overlayCoords,
            String strobeKey,
            int strobeMode,
            boolean auxBoost,
            int entityId
    ) {
        long basePeriod = ("helmet_mod_strobe_helstar6".equals(strobeKey)
                || "helmet_mod_strobe_ru_korsar".equals(strobeKey)
                || "helmet_mod_strobe_cn_nextgen_iff".equals(strobeKey))
                ? 1200L : 1400L;
        long periodMs = auxBoost ? Math.round(basePeriod * 0.82F) : basePeriod;
        long phaseOffset = Math.abs((long) entityId) * 211L;
        long phase = (System.currentTimeMillis() + phaseOffset) % periodMs;

        float pulse = 0.0F;
        if (phase < 110L) {
            pulse = (float) Math.sin((phase / 110.0D) * Math.PI);
        } else if (phase >= 190L && phase < 300L) {
            pulse = (float) Math.sin(((phase - 190L) / 110.0D) * Math.PI);
        } else if (auxBoost && phase >= 380L && phase < 490L) {
            pulse = (float) Math.sin(((phase - 380L) / 110.0D) * Math.PI);
        }
        if (strobeMode != HelmetStorage.IR_STROBE_MODE_GREEN && pulse <= 0.02F) {
            return;
        }

        boolean isGreen = (strobeMode == HelmetStorage.IR_STROBE_MODE_GREEN);
        boolean viewerNvg = NvgClientHandler.isFirstPersonNvgActive();
        float effectivePulse = auxBoost ? Math.min(1.0F, pulse * 1.25F) : pulse;
        if (!isGreen && !viewerNvg) {
            effectivePulse *= 0.08F;
        }
        // 可见绿光模式在脉冲休眠间隙保持 0.35 常亮指示，脉冲峰值使用双层叠加自发光增强爆闪感
        float modelBrightness = isGreen
                ? Math.max(auxBoost ? 0.48F : 0.35F, Math.min(1.0F, effectivePulse * 1.35F))
                : (viewerNvg ? Math.min(1.0F, effectivePulse * 1.35F) : 0.0F);
        if (modelBrightness <= 0.02F && effectivePulse <= 0.015F) {
            return;
        }

        ResourceLocation emissiveTex = ResourceLocation.fromNamespaceAndPath(
                TaczBastionMod.MODID,
                isGreen ? "textures/model/" + strobeKey + "_green_e.png"
                        : "textures/model/" + strobeKey + "_ir_e.png"
        );
        BedrockModel strobeModel = BedrockModelManager.INSTANCE.getSharedModel(strobeKey);
        if (strobeModel != null && modelBrightness > 0.02F) {
            VertexConsumer emissiveVc = new TintedScaledConsumer(
                    bufferSource.getBuffer(RenderType.eyes(emissiveTex)),
                    modelBrightness,
                    modelBrightness,
                    modelBrightness
            );
            strobeModel.renderToBuffer(poseStack, emissiveVc, 0xF000F0, overlayCoords);
            // 峰值期二次加法叠加，让频闪本体灯罩与侧窗明显爆亮
            if (effectivePulse > 0.25F && (isGreen || viewerNvg)) {
                float bloom = Math.min(1.0F, effectivePulse * (auxBoost ? 1.15F : 0.92F));
                VertexConsumer bloomVc = new TintedScaledConsumer(
                        bufferSource.getBuffer(RenderType.eyes(emissiveTex)),
                        bloom,
                        bloom,
                        bloom
                );
                strobeModel.renderToBuffer(poseStack, bloomVc, 0xF000F0, overlayCoords);
            }
        }
        if (effectivePulse <= 0.02F) {
            return;
        }
        pulse = effectivePulse;

        ResourceLocation haloTex = ResourceLocation.fromNamespaceAndPath(
                TaczBastionMod.MODID, "textures/effect/task_light_halo.png");
        VertexConsumer haloVc = bufferSource.getBuffer(RenderType.eyes(haloTex));

        poseStack.pushPose();
        poseStack.translate(0.0F, getStrobeFlareY(strobeKey) / 16.0F, 0.05F / 16.0F);
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();
        BillboardBasis basis = computeBillboardBasis(mat);
        Vector3f center = new Vector3f(0.0F, 0.0F, 0.0F);

        int r = isGreen ? 96 : (viewerNvg ? 255 : 140);
        int g = isGreen ? 255 : (viewerNvg ? 252 : 30);
        int b = isGreen ? 140 : (viewerNvg ? 255 : 90);

        float distScale = 1.0F + Math.max(0.0F, basis.camDist() - 2.0F) * 0.095F;
        float coreR = (0.98F + 0.92F * pulse) * distScale / 16.0F;
        float glowR = (2.25F + 3.25F * pulse) * distScale / 16.0F;
        int coreAlpha = Math.round((viewerNvg || isGreen ? 255.0F : 48.0F) * Math.min(1.0F, pulse * 1.18F));
        int glowAlpha = Math.round((viewerNvg || isGreen ? 228.0F : 36.0F) * Math.min(1.0F, pulse * 1.12F));

        if (coreAlpha > 4) {
            drawBillboardHalo(haloVc, mat, norm, overlayCoords, center, basis.right(), basis.up(), basis.camDir(),
                    coreR, coreAlpha, r, g, b);
            if (pulse > 0.35F && (viewerNvg || isGreen)) {
                drawBillboardHalo(haloVc, mat, norm, overlayCoords, center, basis.right(), basis.up(), basis.camDir(),
                        coreR * 0.85F, coreAlpha, r, g, b);
            }
        }
        if (glowAlpha > 4) {
            drawBillboardHalo(haloVc, mat, norm, overlayCoords, center, basis.right(), basis.up(), basis.camDir(),
                    glowR, glowAlpha, r, g, b);
        }
        poseStack.popPose();
    }

    private static float getStrobeFlareY(String strobeKey) {
        return switch (strobeKey) {
            case "helmet_mod_strobe_ms2000" -> 10.12F;
            case "helmet_mod_strobe_vip" -> 10.08F;
            case "helmet_mod_strobe_helstar6" -> 9.95F;
            case "helmet_mod_strobe_manta" -> 9.85F;
            case "helmet_mod_strobe_spark" -> 9.52F;
            case "helmet_mod_strobe_ru_mayak" -> 10.60F;
            case "helmet_mod_strobe_ru_svetlyachok" -> 10.18F;
            case "helmet_mod_strobe_ru_fss_beacon" -> 10.66F;
            case "helmet_mod_strobe_ru_ars_iff" -> 10.44F;
            case "helmet_mod_strobe_ru_komar" -> 10.74F;
            case "helmet_mod_strobe_ru_korsar" -> 10.62F;
            case "helmet_mod_strobe_cn_ut10" -> 10.64F;
            case "helmet_mod_strobe_cn_ut41" -> 10.76F;
            case "helmet_mod_strobe_cn_spark_lite" -> 10.34F;
            case "helmet_mod_strobe_cn_iff_19" -> 10.66F;
            case "helmet_mod_strobe_cn_sar_beidou" -> 10.82F;
            case "helmet_mod_strobe_cn_nextgen_iff" -> 10.76F;
            default -> 9.74F;
        };
    }

    /**
     * 将 VertexConsumer 的顶点颜色按 RGB 比例缩放，用于在 RenderType.eyes 加法混合下平滑控制自发光模型脉冲亮度与预览色相。
     */
    private static final class TintedScaledConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private final float scaleR;
        private final float scaleG;
        private final float scaleB;

        private TintedScaledConsumer(VertexConsumer delegate, float scaleR, float scaleG, float scaleB) {
            this.delegate = delegate;
            this.scaleR = Math.max(0.0F, Math.min(1.0F, scaleR));
            this.scaleG = Math.max(0.0F, Math.min(1.0F, scaleG));
            this.scaleB = Math.max(0.0F, Math.min(1.0F, scaleB));
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            delegate.color(Math.round(r * scaleR), Math.round(g * scaleG), Math.round(b * scaleB), a);
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            delegate.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            delegate.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            delegate.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            delegate.normal(x, y, z);
            return this;
        }

        @Override
        public void endVertex() {
            delegate.endVertex();
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
            delegate.defaultColor(r, g, b, a);
        }

        @Override
        public void unsetDefaultColor() {
            delegate.unsetDefaultColor();
        }
    }
}
