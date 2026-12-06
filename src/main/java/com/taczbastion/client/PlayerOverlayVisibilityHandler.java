package com.taczbastion.client;

import com.taczbastion.BastionConfig;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.armor.ArmorVisibilityState;
import com.taczbastion.client.renderer.PlayerSkinMaskCache;
import com.taczbastion.compat.CuriosCompat;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.item.TacticalHelmetItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * 在玩家渲染前根据穿戴的可见战术头盔与防弹衣/弹挂状态，
 * 临时隐藏被覆盖的皮肤第二层外层（jacket / sleeve / 全覆面罩或 HIDE 模式下的 hat），渲染完成后立即恢复。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class PlayerOverlayVisibilityHandler {
    public enum HatCoverMode {
        NONE,
        FULL_HIDE,
        MASK_PARTIAL
    }

    private record SavedState(int entityId, boolean hat, boolean jacket, boolean leftSleeve, boolean rightSleeve) {
    }

    private static final Deque<SavedState> SAVED_STACK = new ArrayDeque<>();

    private PlayerOverlayVisibilityHandler() {
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        SAVED_STACK.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide() && event.getLevel() == Minecraft.getInstance().level) {
            SAVED_STACK.clear();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        if (event.isCanceled()) {
            return;
        }
        Player player = event.getEntity();
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        SAVED_STACK.push(new SavedState(
                player.getId(),
                model.hat.visible,
                model.jacket.visible,
                model.leftSleeve.visible,
                model.rightSleeve.visible
        ));

        if (!ArmorVisibilityState.isTacticalDisplayEnabled(player)) {
            return;
        }

        if (getHatCoverMode(player) == HatCoverMode.FULL_HIDE) {
            model.hat.visible = false;
        }

        if (BastionConfig.HIDE_JACKET_WITH_ARMOR.get()) {
            ItemStack visibleCarrier = getVisibleCarrier(player);
            boolean hasRig = hasVisibleChestRig(player);
            if (!visibleCarrier.isEmpty() || hasRig) {
                model.jacket.visible = false;
            }
            if (!visibleCarrier.isEmpty()
                    && visibleCarrier.getItem() instanceof PlateCarrierItem pc
                    && pc.supportsModules()) {
                if (PlateCarrierStorage.hasLeftShoulderModule(visibleCarrier)) {
                    model.leftSleeve.visible = false;
                }
                if (PlateCarrierStorage.hasRightShoulderModule(visibleCarrier)) {
                    model.rightSleeve.visible = false;
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (SAVED_STACK.isEmpty()) {
            return;
        }
        int entityId = event.getEntity().getId();
        boolean hasMatching = false;
        for (SavedState candidate : SAVED_STACK) {
            if (candidate.entityId() == entityId) {
                hasMatching = true;
                break;
            }
        }
        if (!hasMatching) {
            return;
        }
        SavedState saved = SAVED_STACK.pop();
        while (saved.entityId() != entityId && !SAVED_STACK.isEmpty()) {
            saved = SAVED_STACK.pop();
        }
        if (saved.entityId() != entityId) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        model.hat.visible = saved.hat();
        model.jacket.visible = saved.jacket();
        model.leftSleeve.visible = saved.leftSleeve();
        model.rightSleeve.visible = saved.rightSleeve();
    }

    public static ItemStack getVisibleHelmetStack(Player player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack curio = CuriosCompat.getVisibleCurioStack(player, "tactical_helmet",
                st -> st.getItem() instanceof TacticalHelmetItem);
        if (!curio.isEmpty()) {
            return curio;
        }
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        return head.getItem() instanceof TacticalHelmetItem ? head : ItemStack.EMPTY;
    }

    public static boolean hasVisibleHelmet(Player player) {
        return !getVisibleHelmetStack(player).isEmpty();
    }

    public static HatCoverMode getHatCoverMode(Player player) {
        if (player == null || !ArmorVisibilityState.isTacticalDisplayEnabled(player)) {
            return HatCoverMode.NONE;
        }
        ItemStack helmet = getVisibleHelmetStack(player);
        return resolveHatCoverMode(helmet);
    }

    private static boolean isFullHoodGasMask(TacticalHelmetItem th) {
        return th.isStandaloneGasMask() && "gasmask_ru_gp5".equals(th.getModelKey());
    }

    private static HatCoverMode resolveHatCoverMode(ItemStack helmet) {
        BastionConfig.HelmetOverlayMode mode = BastionConfig.HELMET_OVERLAY_MODE.get();
        if (mode == BastionConfig.HelmetOverlayMode.NONE) {
            return HatCoverMode.NONE;
        }
        if (helmet.isEmpty() || !(helmet.getItem() instanceof TacticalHelmetItem th)) {
            return HatCoverMode.NONE;
        }
        if (mode == BastionConfig.HelmetOverlayMode.HIDE) {
            return HatCoverMode.FULL_HIDE;
        }
        if (th.isStandaloneGasMask()) {
            return isFullHoodGasMask(th) ? HatCoverMode.FULL_HIDE : HatCoverMode.MASK_PARTIAL;
        }
        if (th.hasBuiltInVisor() && HelmetStorage.isVisorDown(helmet)) {
            return HatCoverMode.FULL_HIDE;
        }
        ItemStack visorMod = HelmetStorage.getModule(helmet, HelmetStorage.SLOT_VISOR);
        HelmetModuleSpec visorSpec = HelmetModuleSpec.of(visorMod);
        boolean visorDown = !visorMod.isEmpty() && HelmetStorage.isVisorDown(helmet);
        if (visorDown && visorSpec != null
                && (visorSpec.isGasMask() || visorSpec.visorCoverage() == HelmetModuleSpec.VisorCoverage.FULL_FACE)) {
            return HatCoverMode.FULL_HIDE;
        }
        boolean upperCovered = (HelmetStorage.hasGoggles(helmet) && HelmetStorage.isGogglesDown(helmet))
                || (visorDown && visorSpec != null && visorSpec.visorCoverage() == HelmetModuleSpec.VisorCoverage.UPPER_EYE);
        boolean lowerCovered = visorDown && visorSpec != null
                && visorSpec.visorCoverage() == HelmetModuleSpec.VisorCoverage.LOWER_MANDIBLE;
        if (upperCovered && lowerCovered) {
            return HatCoverMode.FULL_HIDE;
        }
        return HatCoverMode.MASK_PARTIAL;
    }

    public static int getSkinMaskFlags(Player player) {
        if (player == null || !ArmorVisibilityState.isTacticalDisplayEnabled(player)) {
            return -1;
        }
        ItemStack helmet = getVisibleHelmetStack(player);
        if (resolveHatCoverMode(helmet) != HatCoverMode.MASK_PARTIAL
                || helmet.isEmpty()
                || !(helmet.getItem() instanceof TacticalHelmetItem th)) {
            return -1;
        }
        if (th.isStandaloneGasMask()) {
            return PlayerSkinMaskCache.FLAG_STANDALONE_GASMASK_FACE;
        }
        int flags = 0;
        if (HelmetStorage.hasHeadset(helmet)
                || !th.supportsRailModules()
                || th.getAcousticProfile().penaltyTooltipKey() != null) {
            flags |= PlayerSkinMaskCache.FLAG_SIDE_EARS;
        }
        ItemStack visorMod = HelmetStorage.getModule(helmet, HelmetStorage.SLOT_VISOR);
        HelmetModuleSpec visorSpec = HelmetModuleSpec.of(visorMod);
        boolean visorDown = !visorMod.isEmpty() && HelmetStorage.isVisorDown(helmet);
        if ((HelmetStorage.hasGoggles(helmet) && HelmetStorage.isGogglesDown(helmet))
                || (visorDown && visorSpec != null && visorSpec.visorCoverage() == HelmetModuleSpec.VisorCoverage.UPPER_EYE)) {
            flags |= PlayerSkinMaskCache.FLAG_UPPER_EYE;
        }
        if (visorDown && visorSpec != null && visorSpec.visorCoverage() == HelmetModuleSpec.VisorCoverage.LOWER_MANDIBLE) {
            flags |= PlayerSkinMaskCache.FLAG_LOWER_MANDIBLE;
        }
        return flags;
    }

    private static ItemStack getVisibleCarrier(Player player) {
        ItemStack curio = CuriosCompat.getVisibleCurioStack(player, "plate_carrier",
                st -> st.getItem() instanceof PlateCarrierItem);
        if (!curio.isEmpty()) {
            return curio;
        }
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        return chest.getItem() instanceof PlateCarrierItem ? chest : ItemStack.EMPTY;
    }

    private static boolean hasVisibleChestRig(Player player) {
        if (player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ChestRigItem) {
            return true;
        }
        return !CuriosCompat.getVisibleCurioStack(player, "chest_rig",
                st -> st.getItem() instanceof ChestRigItem).isEmpty();
    }
}
