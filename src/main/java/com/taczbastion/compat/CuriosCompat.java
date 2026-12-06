package com.taczbastion.compat;

import com.google.common.collect.Multimap;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.CuriosCapability;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurio;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * Curios 软依赖桥接层：
 * 所有对 CuriosApi / ICurio 的直接引用均集中于此，确保未安装 Curios 时模组仍可正常启动并通过原版装备栏穿戴。
 */
public final class CuriosCompat {
    private static final String[] GEAR_SLOTS = {"tactical_helmet", "plate_carrier", "chest_rig"};
    private static final ResourceLocation CURIO_CAP_ID =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "curio_item");

    private CuriosCompat() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded("curios");
    }

    public static ItemStack getCurioStack(LivingEntity entity, String slotId, Predicate<ItemStack> filter) {
        if (!isLoaded() || entity == null) {
            return ItemStack.EMPTY;
        }
        return CurioBridge.getCurioStack(entity, slotId, filter);
    }

    public static ItemStack getVisibleCurioStack(LivingEntity entity, String slotId, Predicate<ItemStack> filter) {
        if (!isLoaded() || entity == null) {
            return ItemStack.EMPTY;
        }
        return CurioBridge.getVisibleCurioStack(entity, slotId, filter);
    }

    public static boolean setCurioStack(LivingEntity entity, String slotId, ItemStack stack) {
        if (!isLoaded() || entity == null) {
            return false;
        }
        return CurioBridge.setCurioStack(entity, slotId, stack);
    }

    public static boolean hasAnyVisibleCurioGear(Player player) {
        if (!isLoaded() || player == null) {
            return false;
        }
        return CurioBridge.hasAnyVisibleCurioGear(player);
    }

    @Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class CapabilityEvents {
        @SubscribeEvent
        public static void onAttachCapabilities(AttachCapabilitiesEvent<ItemStack> event) {
            if (!isLoaded()) {
                return;
            }
            Item item = event.getObject().getItem();
            if (item instanceof PlateCarrierItem || item instanceof TacticalHelmetItem || item instanceof ChestRigItem) {
                CurioBridge.attachCurioCapability(event);
            }
        }
    }

    private static final class CurioBridge {
        private static ItemStack getCurioStack(LivingEntity entity, String slotId, Predicate<ItemStack> filter) {
            return CuriosApi.getCuriosInventory(entity).map(inv ->
                    inv.getStacksHandler(slotId).map(handler -> {
                        IDynamicStackHandler stacks = handler.getStacks();
                        if (stacks.getSlots() <= 0) {
                            return ItemStack.EMPTY;
                        }
                        ItemStack stack = stacks.getStackInSlot(0);
                        return (!stack.isEmpty() && filter.test(stack)) ? stack : ItemStack.EMPTY;
                    }).orElse(ItemStack.EMPTY)
            ).orElse(ItemStack.EMPTY);
        }

        private static ItemStack getVisibleCurioStack(LivingEntity entity, String slotId, Predicate<ItemStack> filter) {
            return CuriosApi.getCuriosInventory(entity).map(inv ->
                    inv.getStacksHandler(slotId).map(handler -> {
                        IDynamicStackHandler stacks = handler.getStacks();
                        if (stacks.getSlots() <= 0) {
                            return ItemStack.EMPTY;
                        }
                        boolean slotVisible = handler.getRenders().isEmpty() || handler.getRenders().get(0);
                        if (!slotVisible) {
                            return ItemStack.EMPTY;
                        }
                        ItemStack stack = stacks.getStackInSlot(0);
                        return (!stack.isEmpty() && filter.test(stack)) ? stack : ItemStack.EMPTY;
                    }).orElse(ItemStack.EMPTY)
            ).orElse(ItemStack.EMPTY);
        }

        private static boolean setCurioStack(LivingEntity entity, String slotId, ItemStack stack) {
            return CuriosApi.getCuriosInventory(entity).map(inv -> {
                ICurioStacksHandler handler = inv.getStacksHandler(slotId).orElse(null);
                if (handler == null || handler.getStacks().getSlots() <= 0) {
                    return false;
                }
                handler.getStacks().setStackInSlot(0, stack);
                return true;
            }).orElse(false);
        }

        private static boolean hasAnyVisibleCurioGear(Player player) {
            return CuriosApi.getCuriosInventory(player).map(inv -> {
                for (String slotId : GEAR_SLOTS) {
                    ICurioStacksHandler handler = inv.getStacksHandler(slotId).orElse(null);
                    if (handler == null || handler.getStacks().getSlots() <= 0) {
                        continue;
                    }
                    boolean slotVisible = handler.getRenders().isEmpty() || handler.getRenders().get(0);
                    if (!slotVisible) {
                        continue;
                    }
                    ItemStack stack = handler.getStacks().getStackInSlot(0);
                    Item item = stack.getItem();
                    if (!stack.isEmpty() && (item instanceof TacticalHelmetItem
                            || item instanceof PlateCarrierItem
                            || item instanceof ChestRigItem)) {
                        return true;
                    }
                }
                return false;
            }).orElse(false);
        }

        private static void attachCurioCapability(AttachCapabilitiesEvent<ItemStack> event) {
            ItemStack stack = event.getObject();
            ICurio curio = new ICurio() {
                @Override
                public ItemStack getStack() {
                    return stack;
                }

                @Override
                public boolean canEquip(SlotContext slotContext) {
                    return ArmorSlotHelper.canEquipInCurioSlot(slotContext.entity(), slotContext.identifier(), stack);
                }

                @Override
                public boolean canEquipFromUse(SlotContext slotContext) {
                    return stack.getItem() instanceof TacticalHelmetItem helmet
                            && !helmet.supportsRefit()
                            && ArmorSlotHelper.canEquipInCurioSlot(slotContext.entity(), slotContext.identifier(), stack);
                }

                @Override
                public Multimap<Attribute, AttributeModifier> getAttributeModifiers(SlotContext slotContext, UUID uuid) {
                    Item item = stack.getItem();
                    if (item instanceof PlateCarrierItem pc) {
                        return pc.buildWearerAttributes(uuid, stack);
                    }
                    if (item instanceof TacticalHelmetItem helmet) {
                        return helmet.buildWearerAttributes(uuid, stack);
                    }
                    if (item instanceof ChestRigItem rig) {
                        return rig.buildWearerAttributes(uuid, stack);
                    }
                    return ICurio.super.getAttributeModifiers(slotContext, uuid);
                }
            };
            LazyOptional<ICurio> opt = LazyOptional.of(() -> curio);
            event.addCapability(CURIO_CAP_ID, new ICapabilityProvider() {
                @Override
                public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
                    return CuriosCapability.ITEM.orEmpty(cap, opt);
                }
            });
            event.addListener(opt::invalidate);
        }
    }
}
