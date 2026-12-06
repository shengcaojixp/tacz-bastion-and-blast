package com.taczbastion.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.compat.CuriosCompat;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.TacticalHelmetItem;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * 原版装备栏 3D 护具渲染层：
 * 当玩家将战术头盔、防弹衣或弹挂穿戴在原版头盔/胸甲槽位时，依然渲染精细的 Bedrock 3D 模型与弹孔贴花。
 */
public final class TacticalVanillaArmorLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public TacticalVanillaArmorLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            AbstractClientPlayer player,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (head.getItem() instanceof TacticalHelmetItem helmet) {
            TacticalArmorRenderHelper.renderEquippedPiece(
                    player, head, helmet.getModelKey(), TacticalCurioRenderer.AttachType.HEAD,
                    getParentModel(), poseStack, bufferSource, packedLight, partialTicks, ItemStack.EMPTY
            );
        }

        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.getItem() instanceof PlateCarrierItem pc) {
            TacticalArmorRenderHelper.renderEquippedPiece(
                    player, chest, pc.getModelKey(), TacticalCurioRenderer.AttachType.BODY,
                    getParentModel(), poseStack, bufferSource, packedLight, partialTicks, ItemStack.EMPTY
            );
        } else if (chest.getItem() instanceof ChestRigItem rig) {
            ItemStack visibleCarrier = CuriosCompat.getVisibleCurioStack(
                    player, "plate_carrier", st -> st.getItem() instanceof PlateCarrierItem);
            TacticalArmorRenderHelper.renderEquippedPiece(
                    player, chest, rig.getModelKey(), TacticalCurioRenderer.AttachType.CHEST_RIG,
                    getParentModel(), poseStack, bufferSource, packedLight, partialTicks, visibleCarrier
            );
        }
    }
}
