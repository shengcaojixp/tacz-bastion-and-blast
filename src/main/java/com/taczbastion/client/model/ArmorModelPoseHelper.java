package com.taczbastion.client.model;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.api.ChestRigOverlayProfile;
import com.taczbastion.entity.BallisticDummyEntity;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.item.TacticalHelmetItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * 统一驱动 3D 装备模型的“插板鼓包”、“弹匣/携行袋随装填格数鼓起或干瘪”以及“每25%耐久触发的局部破损贴片”骨骼状态
 */
public final class ArmorModelPoseHelper {
    private ArmorModelPoseHelper() {
    }

    public static void applyForStack(BedrockModel model, String key, ItemStack stack) {
        if ("ops_core_fast_mt".equals(key)) {
            int helmetMask = (stack.getItem() instanceof TacticalHelmetItem)
                    ? PlateCarrierStorage.getHelmetScarsMask(stack)
                    : 0;
            applyHelmetState(model, helmetMask);
            return;
        }
        if (stack.getItem() instanceof TacticalHelmetItem th && th.hasBuiltInVisor()) {
            BedrockBone visorBone = model.getBone("builtin_visor");
            if (visorBone != null) {
                if (com.taczbastion.item.HelmetStorage.isVisorDown(stack)) {
                    visorBone.rotation.identity();
                } else {
                    visorBone.rotation.identity().rotateX((float) Math.toRadians(76.0F));
                }
            }
            return;
        }
        if (stack.getItem() instanceof ChestRigItem rig) {
            int rigMask = PlateCarrierStorage.getRigPouchFillMask(stack);
            applyChestRigState(model, rig.getSpec(), rigMask);
            return;
        }
        if (stack.getItem() instanceof PlateCarrierItem pc) {
            boolean hasFront = pc.supportsPlates() && PlateCarrierStorage.hasPlate(stack, PlateCarrierStorage.SLOT_FRONT);
            boolean hasBack = pc.supportsPlates() && PlateCarrierStorage.hasPlate(stack, PlateCarrierStorage.SLOT_BACK);
            int frontMask = PlateCarrierStorage.getCarrierSideScarsMask(stack, PlateCarrierStorage.SLOT_FRONT);
            int backMask = PlateCarrierStorage.getCarrierSideScarsMask(stack, PlateCarrierStorage.SLOT_BACK);
            int pouchMask = PlateCarrierStorage.getCarrierPouchFillMask(stack);
            boolean hasLeftShoulder = pc.supportsModules() && PlateCarrierStorage.hasLeftShoulderModule(stack);
            boolean hasRightShoulder = pc.supportsModules() && PlateCarrierStorage.hasRightShoulderModule(stack);
            boolean hasGroin = pc.supportsModules() && PlateCarrierStorage.hasGroinModule(stack);
            float backpackFillRatio = pc.getBackpackSlots() > 0
                    ? Mth.clamp((float) PlateCarrierStorage.getCarrierBackpackFilledCount(stack) / pc.getBackpackSlots(), 0.0F, 1.0F)
                    : 0.0F;
            applyCarrierState(model, key, hasFront, hasBack, frontMask, backMask, pouchMask,
                    hasLeftShoulder, hasRightShoulder, hasGroin, backpackFillRatio);
        }
    }

    public static void applyForDummy(BedrockModel model, String key, BallisticDummyEntity dummy) {
        ItemStack helmetStack = dummy.getVisualHelmetStack();
        if (helmetStack.getItem() instanceof TacticalHelmetItem th && th.getModelKey().equals(key)) {
            if ("ops_core_fast_mt".equals(key)) {
                applyHelmetState(model, dummy.getVisualHelmetScars());
            } else if (th.hasBuiltInVisor()) {
                BedrockBone visorBone = model.getBone("builtin_visor");
                if (visorBone != null) {
                    if (com.taczbastion.item.HelmetStorage.isVisorDown(helmetStack)) {
                        visorBone.rotation.identity();
                    } else {
                        visorBone.rotation.identity().rotateX((float) Math.toRadians(76.0F));
                    }
                }
            }
            return;
        }
        if ("ops_core_fast_mt".equals(key)) {
            applyHelmetState(model, dummy.getVisualHelmetScars());
        } else if (com.taczbastion.item.ChestRigSpec.of(key) != null) {
            applyChestRigState(model, com.taczbastion.item.ChestRigSpec.ofOrDefault(key), dummy.getVisualRigPouchMask());
        } else if (key != null && !key.isEmpty()) {
            applyCarrierState(
                    model,
                    key,
                    dummy.hasVisualFrontPlate(),
                    dummy.hasVisualBackPlate(),
                    dummy.getVisualFrontScars(),
                    dummy.getVisualBackScars(),
                    dummy.getVisualCarrierPouchMask(),
                    dummy.hasVisualLeftShoulderModule(),
                    dummy.hasVisualRightShoulderModule(),
                    dummy.hasVisualGroinModule()
            );
        }
    }

    public static void applyHelmetState(BedrockModel model, int helmetScarsMask) {
        for (int i = 0; i < PlateCarrierStorage.HELMET_SCAR_COUNT; i++) {
            setVisible(model, "scar_h_" + i, (helmetScarsMask & (1 << i)) != 0);
        }
    }

    public static void applyChestRigState(BedrockModel model, int rigPouchMask) {
        applyChestRigState(model, com.taczbastion.item.ChestRigSpec.CN_TYPE56, rigPouchMask);
    }

    public static void applyChestRigState(BedrockModel model, com.taczbastion.item.ChestRigSpec spec, int rigPouchMask) {
        int visualCount = Math.max(6, spec.visualPouchCount());
        int totalSlots = Math.max(visualCount, spec.pouchSlots());
        for (int i = 0; i < visualCount; i++) {
            boolean filled = (rigPouchMask & (1 << i)) != 0;
            // 若该弹挂无臀包但总格数 > visualCount，超出格位按模映射到对应可视袋位同步鼓起
            if (!filled && !spec.hasButtpack() && totalSlots > visualCount) {
                for (int s = visualCount + i; s < totalSlots; s += visualCount) {
                    if ((rigPouchMask & (1 << s)) != 0) {
                        filled = true;
                        break;
                    }
                }
            }
            setVisible(model, "pouch_bulge_" + i, filled);
            setVisible(model, "pouch_flat_" + i, !filled);
        }
        // 后腰臀包/背袋鼓包骨骼：只要第 visualCount 及之后的副包格位装有任意物品即鼓起
        if (spec.hasButtpack()) {
            boolean buttFilled = false;
            for (int s = visualCount; s < totalSlots; s++) {
                if ((rigPouchMask & (1 << s)) != 0) {
                    buttFilled = true;
                    break;
                }
            }
            setVisible(model, "buttpack_bulge", buttFilled);
            setVisible(model, "buttpack_flat", !buttFilled);
        }
    }

    public static void applyCarrierState(
            BedrockModel model,
            String key,
            boolean hasFrontPlate,
            boolean hasBackPlate,
            int frontScarsMask,
            int backScarsMask,
            int pouchFillMask,
            boolean hasLeftShoulderModule,
            boolean hasRightShoulderModule,
            boolean hasGroinModule
    ) {
        applyCarrierState(model, key, hasFrontPlate, hasBackPlate, frontScarsMask, backScarsMask, pouchFillMask,
                hasLeftShoulderModule, hasRightShoulderModule, hasGroinModule, 0.0F);
    }

    public static void applyCarrierState(
            BedrockModel model,
            String key,
            boolean hasFrontPlate,
            boolean hasBackPlate,
            int frontScarsMask,
            int backScarsMask,
            int pouchFillMask,
            boolean hasLeftShoulderModule,
            boolean hasRightShoulderModule,
            boolean hasGroinModule,
            float backpackFillRatio
    ) {
        setVisible(model, "front_plate_bulge", hasFrontPlate);
        setVisible(model, "back_plate_bulge", hasBackPlate);

        // 装入前/后插板时，若有独立 front_panel / back_panel 骨骼则整体顶出 0.55px（保留正面/背部 MOLLE 与拉手纹理不被遮挡）
        BedrockBone frontPanel = model.getBone("front_panel");
        if (frontPanel != null) {
            frontPanel.z = hasFrontPlate ? -0.55F : 0.0F;
        }
        BedrockBone backPanel = model.getBone("back_panel");
        if (backPanel != null) {
            backPanel.z = hasBackPlate ? 0.55F : 0.0F;
        }

        // 装入前插板时把前胸弹匣袋一同向前顶出 0.60px
        BedrockBone frontPouches = model.getBone("front_pouches");
        if (frontPouches != null) {
            frontPouches.z = hasFrontPlate ? -0.60F : 0.0F;
        } else if (frontPanel != null) {
            float pouchZ = hasFrontPlate ? -0.55F : 0.0F;
            for (int i = 0; i < 6; i++) {
                setOffsetZ(model, "mag_flat_" + i, pouchZ);
                setOffsetZ(model, "mag_bulge_" + i, pouchZ);
            }
        }

        boolean is6B45 = "body_armor_6b45".equals(key);
        int leftDoubleCount = 0;
        int rightDoubleCount = 0;
        if (is6B45) {
            leftDoubleCount = ((pouchFillMask & 1) != 0 ? 1 : 0) + ((pouchFillMask & 2) != 0 ? 1 : 0);
            rightDoubleCount = ((pouchFillMask & 4) != 0 ? 1 : 0) + ((pouchFillMask & 8) != 0 ? 1 : 0);
            applyDoublePouchBones(model, 0, leftDoubleCount);
            applyDoublePouchBones(model, 1, rightDoubleCount);
        } else {
            for (int i = 0; i < 6; i++) {
                boolean filled = (pouchFillMask & (1 << i)) != 0;
                setVisible(model, "mag_bulge_" + i, filled);
                setVisible(model, "mag_flat_" + i, !filled);
            }
        }

        // 背部突击背包随装填比例连续鼓起（同时补偿 Z 轴锚点确保始终贴紧背板），并在装入后插板时同步后移避免穿模
        boolean hasBackpackItems = backpackFillRatio > 0.0F;
        float plateShiftZ = hasBackPlate ? 0.55F : 0.0F;
        BedrockBone packFlat = model.getBone("backpack_flat");
        if (packFlat != null) {
            packFlat.visible = !hasBackpackItems;
            packFlat.z = plateShiftZ;
        }
        BedrockBone packBulge = model.getBone("backpack_bulge");
        if (packBulge != null) {
            packBulge.visible = hasBackpackItems;
            if (hasBackpackItems) {
                float zScale = 0.45F + 0.80F * Mth.clamp(backpackFillRatio, 0.0F, 1.0F);
                float xScale = 0.96F + 0.10F * Mth.clamp(backpackFillRatio, 0.0F, 1.0F);
                packBulge.xScale = xScale;
                packBulge.zScale = zScale;
                packBulge.z = plateShiftZ + 2.60F * (1.0F - zScale);
            } else {
                packBulge.xScale = 1.0F;
                packBulge.zScale = 1.0F;
                packBulge.z = plateShiftZ;
            }
        }

        // 胸口魔术贴旗帜章位默认保持空置无旗帜，后续由玩家自行装配旗帜装饰配件后再显示
        setVisible(model, "chest_flag_patch", false);

        // 模块化防弹衣的护肩与护裆改由 ModularModuleRenderer 读取实际装配的配件物品独立渲染（支持左右肩混搭不同型号），此处隐藏背心自带骨骼
        setVisible(model, "shoulder_left", false);
        setVisible(model, "shoulder_right", false);
        setVisible(model, "groin_flap", false);
        resetRotation(model, "shoulder_left");
        resetRotation(model, "shoulder_right");
        resetRotation(model, "groin_flap");
    }

    /**
     * 驱动穿戴在玩家身上的随动附属护具骨骼（兼容任何改写 HumanoidModel 骨骼角度的动作/姿态模组）：
     * - 6B45 左右三角肌护肩跟随手臂俯仰/外展做阻尼随动，避免举枪瞄准、挥砍或攀爬时穿模；
     * - 6B45 下腹护裆随大腿前抬幅度向前微微掀起，避免高抬腿、蹲伏、滑铲时穿透大腿。
     */
    public static void applyHumanoidArticulation(BedrockModel model, String key, HumanoidModel<?> humanoid) {
        if (model.getBone("shoulder_left") == null
                && model.getBone("shoulder_right") == null
                && model.getBone("groin_flap") == null) {
            return;
        }
        float bodyPitch = humanoid.body.xRot;
        float bodyYaw = humanoid.body.yRot;

        // 注意 Bedrock 模型 X=-x 经 TacticalCurioRenderer scale(-1,-1,1) 后，
        // shoulder_left (pivot x=-5) 实际渲染在玩家右侧手臂 (humanoid.rightArm)，shoulder_right 渲染在左侧手臂 (humanoid.leftArm)
        applyShoulderFollow(
                model.getBone("shoulder_left"),
                humanoid.rightArm.xRot - bodyPitch,
                humanoid.rightArm.yRot - bodyYaw,
                humanoid.rightArm.zRot
        );
        applyShoulderFollow(
                model.getBone("shoulder_right"),
                humanoid.leftArm.xRot - bodyPitch,
                humanoid.leftArm.yRot - bodyYaw,
                humanoid.leftArm.zRot
        );

        BedrockBone groin = model.getBone("groin_flap");
        if (groin != null) {
            float maxForwardThigh = Math.max(
                    0.0F,
                    Math.max(-(humanoid.leftLeg.xRot - bodyPitch), -(humanoid.rightLeg.xRot - bodyPitch))
            );
            float liftRad = Mth.clamp(maxForwardThigh * 0.42F, 0.0F, 0.50F);
            groin.rotation.identity().rotateX(liftRad);
        }
    }

    private static void applyShoulderFollow(BedrockBone bone, float armPitch, float armYaw, float armRoll) {
        if (bone == null) {
            return;
        }
        // scale(-1, -1, 1) 坐标翻转下，绕 X/Y 旋转方向取反、绕 Z 保持一致；紧跟 90% 手臂俯仰使贴肩甲不穿模
        float pitch = Mth.clamp(-armPitch * 0.90F, -0.55F, 1.42F);
        float yaw = Mth.clamp(-armYaw * 0.50F, -0.45F, 0.45F);
        float roll = Mth.clamp(armRoll * 0.85F, -0.60F, 0.60F);
        bone.rotation.identity().rotateZYX(roll, yaw, pitch);
    }

    private static void applyDoublePouchBones(BedrockModel model, int pairIdx, int fillCount) {
        setVisible(model, "mag_flat_" + pairIdx, fillCount == 0);
        setVisible(model, "mag_half_" + pairIdx, fillCount == 1);
        setVisible(model, "mag_bulge_" + pairIdx, fillCount >= 2);
    }

    private static void setVisible(BedrockModel model, String boneName, boolean visible) {
        BedrockBone bone = model.getBone(boneName);
        if (bone != null) {
            bone.visible = visible;
        }
    }

    private static void resetRotation(BedrockModel model, String boneName) {
        BedrockBone bone = model.getBone(boneName);
        if (bone != null) {
            bone.rotation.identity();
        }
    }

    private static void setOffsetZ(BedrockModel model, String boneName, float z) {
        BedrockBone bone = model.getBone(boneName);
        if (bone != null) {
            bone.z = z;
        }
    }

    /**
     * 当同时穿戴防弹衣与 56 式弹挂时，按背心包覆规格、前后插板与前胸弹匣袋鼓包动态缩放并微调 Z 轴，
     * 使弹挂从前胸、两侧到背部肩带自然贴附在防弹衣外表面而不穿模重叠。
     */
    public static void applyChestRigOverlayTransform(
            PoseStack poseStack,
            ChestRigOverlayProfile profile,
            boolean hasFrontPlate,
            boolean hasBackPlate,
            boolean hasFrontPouchFill
    ) {
        float frontTargetPx;
        if (hasFrontPouchFill) {
            frontTargetPx = profile.frontWithPouchesPx();
        } else if (hasFrontPlate) {
            frontTargetPx = profile.frontWithPlatePx();
        } else {
            frontTargetPx = profile.frontNoPlatePx();
        }
        float backTargetPx = hasBackPlate ? profile.backWithPlatePx() : profile.backNoPlatePx();

        // type_56_chest_rig 主体 Z 轴跨度为 [-3.20, +2.65]，总厚 5.85px
        float sz = (backTargetPx - frontTargetPx) / 5.85F;
        float tzPx = backTargetPx - 2.65F * sz;

        poseStack.translate(0.0F, 0.0F, tzPx / 16.0F);
        poseStack.scale(profile.scaleX(), profile.scaleY(), sz);
    }
}
