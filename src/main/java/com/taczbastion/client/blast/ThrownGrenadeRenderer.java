package com.taczbastion.client.blast;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.blast.ThrownGrenadeEntity;
import com.taczbastion.client.model.BedrockModelManager;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 飞行/弹跳中战术投掷物 3D Bedrock 渲染器：
 * - 复用 BedrockModelManager 共享模型，实时根据 pull/spoon 状态隐藏 pin 与 spoon 骨骼并在渲染后复原；
 * - 仅在真正触地或无重力静止时判定横卧（防止高抛最高点零速空中瞬切横卧），并以 3.5-tick 平滑过渡自然倒伏；
 * - 按具体型号区分几何质心高度与横卧贴地半径（67 式/77-1/燃烧瓶/9 款瘦身闪光弹/球形雷/罐体），避免浮空或陷地；
 * - 燃烧瓶（grenade_ru_molotov）使用 entityTranslucent 渲染半透明玻璃瓶身。
 */
public class ThrownGrenadeRenderer extends EntityRenderer<ThrownGrenadeEntity> {
    private static final float REST_TRANSITION_TICKS = 3.5F;

    private static final class PoseTransition {
        float settleStartAge = -1.0F;
        float lastYaw = 0.0F;
        float lastPitch = 0.0F;
        float lastRoll = 0.0F;
        long lastSeenGameTime = 0L;
    }

    private static final Map<Integer, PoseTransition> TRANSITIONS = new HashMap<>();

    public ThrownGrenadeRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.14F;
    }

    @Override
    public ResourceLocation getTextureLocation(ThrownGrenadeEntity entity) {
        return BedrockModelManager.INSTANCE.getTexture(entity.getModelKey());
    }

    @Override
    public void render(
            ThrownGrenadeEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        String modelKey = entity.getModelKey();
        if (modelKey == null || modelKey.isEmpty()) {
            return;
        }
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);

        BedrockBone pinBone = model.getBone("pin");
        BedrockBone spoonBone = model.getBone("spoon");
        boolean prevPinVisible = pinBone == null || pinBone.visible;
        boolean prevSpoonVisible = spoonBone == null || spoonBone.visible;

        if (pinBone != null) {
            pinBone.visible = !entity.isPinPulled();
        }
        if (spoonBone != null) {
            spoonBone.visible = !entity.isSpoonEjected();
        }

        try {
            poseStack.pushPose();
            float centerYPx = resolveCenterYPx(modelKey);
            float halfHeightBlocks = centerYPx / 16.0F;
            float restOffsetBlocks = resolveRestOffsetBlocks(modelKey);

            Vec3 vel = entity.getDeltaMovement();
            float speed = (float) vel.length();
            float ageInTicks = entity.tickCount + partialTick;
            long gameTime = entity.level().getGameTime();

            boolean isResting = entity.onGround() || (entity.isNoGravity() && speed < 0.035F);

            PoseTransition state = TRANSITIONS.computeIfAbsent(entity.getId(), k -> new PoseTransition());
            state.lastSeenGameTime = gameTime;
            if (TRANSITIONS.size() > 64) {
                pruneStaleTransitions(gameTime);
            }

            float travelYaw = (vel.horizontalDistanceSqr() > 1.0E-5D)
                    ? (float) (Mth.atan2(vel.x, vel.z) * Mth.RAD_TO_DEG)
                    : entityYaw;
            float spinRate = 18.0F + Math.min(speed, 1.8F) * 26.0F;
            float rollSeed = ((entity.getId() & 1) == 0 ? 1.0F : -1.0F);
            float flightYaw = travelYaw + ageInTicks * 6.5F * rollSeed;
            float flightPitch = ageInTicks * spinRate;
            float flightRoll = ageInTicks * 11.5F * rollSeed;
            float flightPivotY = Math.max(restOffsetBlocks, halfHeightBlocks * 0.78F);

            float restYaw = ((entity.getId() * 73) % 360);
            float renderPivotY;
            float renderYaw;
            float renderPitch;
            float renderRoll;

            if (isResting) {
                if (state.settleStartAge < 0.0F) {
                    state.settleStartAge = ageInTicks;
                }
                float t = Mth.clamp((ageInTicks - state.settleStartAge) / REST_TRANSITION_TICKS, 0.0F, 1.0F);
                float smooth = t * t * (3.0F - 2.0F * t);
                renderPivotY = Mth.lerp(smooth, flightPivotY, restOffsetBlocks);
                renderYaw = Mth.rotLerp(smooth, state.lastYaw, restYaw);
                renderPitch = Mth.rotLerp(smooth, state.lastPitch, 90.0F);
                renderRoll = Mth.rotLerp(smooth, state.lastRoll, 0.0F);
            } else {
                state.settleStartAge = -1.0F;
                state.lastYaw = flightYaw;
                state.lastPitch = flightPitch;
                state.lastRoll = flightRoll;
                renderPivotY = flightPivotY;
                renderYaw = flightYaw;
                renderPitch = flightPitch;
                renderRoll = flightRoll;
            }

            poseStack.translate(0.0F, renderPivotY, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(renderYaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(renderPitch));
            poseStack.mulPose(Axis.ZP.rotationDegrees(renderRoll));

            // 模型底部位于 Y=0，向下偏移质心使模型围绕真实几何中心旋转与贴地
            poseStack.translate(0.0F, -halfHeightBlocks, 0.0F);

            boolean translucent = "grenade_ru_molotov".equals(modelKey);
            RenderType renderType = translucent
                    ? RenderType.entityTranslucent(texture)
                    : RenderType.entityCutoutNoCull(texture);
            model.renderToBuffer(
                    poseStack,
                    bufferSource.getBuffer(renderType),
                    packedLight,
                    OverlayTexture.NO_OVERLAY
            );
            poseStack.popPose();
        } finally {
            if (pinBone != null) {
                pinBone.visible = prevPinVisible;
            }
            if (spoonBone != null) {
                spoonBone.visible = prevSpoonVisible;
            }
        }

        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    public static void clearTransitions() {
        TRANSITIONS.clear();
    }

    private static void pruneStaleTransitions(long nowGameTime) {
        Iterator<Map.Entry<Integer, PoseTransition>> it = TRANSITIONS.entrySet().iterator();
        while (it.hasNext()) {
            long diff = nowGameTime - it.next().getValue().lastSeenGameTime;
            if (diff < 0L || diff > 200L) {
                it.remove();
            }
        }
    }

    private static float resolveCenterYPx(String modelKey) {
        return switch (modelKey) {
            case "grenade_cn_type67" -> 5.08F;
            case "grenade_cn_type77_1" -> 3.90F;
            case "grenade_ru_molotov" -> 3.68F;
            // 9 款瘦身/防滚闪光弹（半高适配修长筒体）
            case "grenade_us_m7290", "grenade_ru_fakel", "grenade_cn_fb9" -> 3.06F;
            case "grenade_us_m84", "grenade_us_mk141", "grenade_ru_zarya2",
                    "grenade_cn_jz1", "grenade_cn_dsb151" -> 2.86F;
            case "grenade_ru_zarya3" -> 2.58F;
            // 球形/卵形破片手雷
            case "grenade_us_m67", "grenade_us_m26a1", "grenade_us_mk2",
                    "grenade_ru_f1", "grenade_ru_rgd5", "grenade_ru_rgn", "grenade_ru_rgo",
                    "grenade_cn_type82_2", "grenade_cn_type86" -> 2.35F;
            // 标准罐体（烟幕/燃烧/进攻/温压/白磷/催泪/RG-42/ET-MP）
            default -> 2.85F;
        };
    }

    /**
     * 按型号区分横卧时质心距地高度（方块单位，等于横截面半宽 / 16），确保贴地不浮空也不半截陷地。
     */
    private static float resolveRestOffsetBlocks(String modelKey) {
        float radiusPx = switch (modelKey) {
            case "grenade_cn_type67" -> 1.36F;
            case "grenade_cn_type77_1" -> 1.32F;
            case "grenade_ru_molotov" -> 1.32F;
            // 8 款真镂空细长闪光弹（外径 W ≈ 1.58~1.70px -> 横卧半径 ~0.84px）
            case "grenade_us_m84", "grenade_us_mk141", "grenade_us_m7290",
                    "grenade_ru_zarya2", "grenade_ru_fakel",
                    "grenade_cn_jz1", "grenade_cn_dsb151", "grenade_cn_fb9" -> 0.84F;
            // 俄系防滚紧凑型 Zarya-3（胶靴 W ≈ 2.04px -> 横卧半径 ~1.02px）
            case "grenade_ru_zarya3" -> 1.02F;
            // 球形/卵形手雷（W ≈ 2.9~3.1px -> 横卧半径 ~1.50px）
            case "grenade_us_m67", "grenade_us_m26a1", "grenade_us_mk2",
                    "grenade_ru_f1", "grenade_ru_rgd5", "grenade_ru_rgn", "grenade_ru_rgo",
                    "grenade_cn_type82_2", "grenade_cn_type86" -> 1.50F;
            // 标准罐体（W ≈ 2.6~2.8px -> 横卧半径 ~1.36px）
            default -> 1.36F;
        };
        return radiusPx / 16.0F;
    }
}
