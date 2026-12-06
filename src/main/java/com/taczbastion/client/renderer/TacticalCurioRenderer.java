package com.taczbastion.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.compat.CuriosCompat;
import com.taczbastion.item.PlateCarrierItem;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.ICurioRenderer;

/**
 * Curios 玩家 3D 穿戴渲染器（仅在安装了 Curios 时加载）。
 */
public final class TacticalCurioRenderer implements ICurioRenderer {
    public enum AttachType {
        HEAD,
        BODY,
        CHEST_RIG
    }

    private final String modelKey;
    private final AttachType attachType;

    public TacticalCurioRenderer(String modelKey, AttachType attachType) {
        this.modelKey = modelKey;
        this.attachType = attachType;
    }

    @Override
    public <T extends LivingEntity, M extends EntityModel<T>> void render(
            ItemStack stack, SlotContext slotContext, PoseStack poseStack,
            RenderLayerParent<T, M> renderLayerParent, MultiBufferSource bufferSource,
            int packedLight, float limbSwing, float limbSwingAmount, float partialTicks,
            float ageInTicks, float netHeadYaw, float headPitch) {
        if (!slotContext.visible()) {
            return;
        }
        if (!(renderLayerParent.getModel() instanceof HumanoidModel<?> humanoid)) {
            return;
        }
        LivingEntity entity = slotContext.entity();
        ItemStack visibleCarrier = attachType == AttachType.CHEST_RIG ? getVisibleCarrier(entity) : ItemStack.EMPTY;
        TacticalArmorRenderHelper.renderEquippedPiece(
                entity, stack, modelKey, attachType, humanoid,
                poseStack, bufferSource, packedLight, partialTicks, visibleCarrier
        );
    }

    private static ItemStack getVisibleCarrier(LivingEntity entity) {
        ItemStack curioCarrier = CuriosCompat.getVisibleCurioStack(entity, "plate_carrier",
                st -> st.getItem() instanceof PlateCarrierItem);
        if (!curioCarrier.isEmpty()) {
            return curioCarrier;
        }
        ItemStack vanillaChest = entity.getItemBySlot(EquipmentSlot.CHEST);
        return vanillaChest.getItem() instanceof PlateCarrierItem ? vanillaChest : ItemStack.EMPTY;
    }
}
