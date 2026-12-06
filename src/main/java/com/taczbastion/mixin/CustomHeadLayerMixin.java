package com.taczbastion.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.item.TacticalHelmetItem;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 跳过原版 CustomHeadLayer 对玩家已装备 TacticalHelmetItem 的重复渲染：
 * TacticalHelmetItem 继承普通 Item 而非 ArmorItem，若不拦截会被 CustomHeadLayer 以 0.53x 缩小尺寸再画一遍，
 * 导致第三人称下小号头盔及夜视仪镜筒卡在正常头盔模型内部。
 */
@Mixin(CustomHeadLayer.class)
public abstract class CustomHeadLayerMixin<T extends LivingEntity, M extends EntityModel<T> & HeadedModel> {
    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void taczBastion$skipTacticalHelmetDuplicateRender(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            T livingEntity,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch,
            CallbackInfo ci
    ) {
        if (livingEntity instanceof Player
                && livingEntity.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof TacticalHelmetItem) {
            ci.cancel();
        }
    }
}
