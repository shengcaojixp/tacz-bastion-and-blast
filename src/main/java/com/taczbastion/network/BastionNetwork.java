package com.taczbastion.network;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.armor.ArmorVisibilityState;
import com.taczbastion.armor.TaskLightBlockManager;
import com.taczbastion.entity.BallisticDummyEntity;
import com.taczbastion.entity.LinkedDummyConfig;
import com.taczbastion.entity.LinkedDummyTracker;
import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.LinkedBallisticDummyItem;
import com.taczbastion.item.ModularArmorPieceItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.menu.ChestRigMenu;
import com.taczbastion.menu.HelmetMenu;
import com.taczbastion.menu.PlateCarrierMenu;
import com.taczbastion.registry.ModRecipes;
import com.taczbastion.registry.ModSounds;
import com.taczbastion.util.ArmorSlotHelper;
import com.taczbastion.workbench.TacticalWorkbenchBlockEntity;
import com.taczbastion.workbench.TacticalWorkbenchMenu;
import com.taczbastion.workbench.TacticalWorkbenchRecipe;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * 模组网络通道：同步玩家在饰品栏切换“显示/隐藏战术护甲外观”的状态，保证多人联机互看一致
 */
public final class BastionNetwork {
    private static final String PROTOCOL_VERSION = "1";
    private static final ResourceLocation EMPTY_PREVIEW_ID = ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "empty_preview");
    private static final Map<UUID, Long> LAST_PREVIEW_MS = new ConcurrentHashMap<>();

    private static boolean isInteractivePlayer(@Nullable ServerPlayer player) {
        return player != null && player.isAlive() && !player.isSpectator();
    }
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int packetId = 0;

    private BastionNetwork() {
    }

    public static void register() {
        CHANNEL.messageBuilder(C2SToggleArmorDisplayPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> buf.writeBoolean(msg.enabled()))
                .decoder(buf -> new C2SToggleArmorDisplayPacket(buf.readBoolean()))
                .consumerMainThread(C2SToggleArmorDisplayPacket::handle)
                .add();

        CHANNEL.messageBuilder(S2CSyncArmorDisplayPacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.entityId());
                    buf.writeBoolean(msg.enabled());
                })
                .decoder(buf -> new S2CSyncArmorDisplayPacket(buf.readInt(), buf.readBoolean()))
                .consumerMainThread(S2CSyncArmorDisplayPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SRefitCarrierPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.containerId());
                    buf.writeInt(msg.targetCategory());
                    buf.writeInt(msg.playerInvSlot());
                    buf.writeBoolean(msg.animated());
                })
                .decoder(buf -> new C2SRefitCarrierPacket(buf.readInt(), buf.readInt(), buf.readInt(), buf.readBoolean()))
                .consumerMainThread(C2SRefitCarrierPacket::handle)
                .add();

        CHANNEL.messageBuilder(S2CSyncCarrierStackPacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.containerId());
                    buf.writeEnum(msg.target());
                    buf.writeNbt(msg.tag());
                })
                .decoder(buf -> new S2CSyncCarrierStackPacket(
                        buf.readInt(),
                        buf.readEnum(BaseHeldItemMenu.ContainerTarget.class),
                        buf.readNbt()
                ))
                .consumerMainThread(S2CSyncCarrierStackPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SOpenPouchMenuPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> buf.writeEnum(msg.target()))
                .decoder(buf -> new C2SOpenPouchMenuPacket(buf.readEnum(BaseHeldItemMenu.ContainerTarget.class)))
                .consumerMainThread(C2SOpenPouchMenuPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SToggleHelmetNvgPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                })
                .decoder(buf -> new C2SToggleHelmetNvgPacket())
                .consumerMainThread(C2SToggleHelmetNvgPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SToggleHelmetTaskLightPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeBoolean(msg.useBlockFallback());
                    buf.writeByte(msg.targetMask());
                    buf.writeByte(msg.modeOverride());
                })
                .decoder(buf -> new C2SToggleHelmetTaskLightPacket(buf.readBoolean(), buf.readByte(), buf.readByte()))
                .consumerMainThread(C2SToggleHelmetTaskLightPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SToggleIrStrobePacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> buf.writeByte(msg.modeOverride()))
                .decoder(buf -> new C2SToggleIrStrobePacket(buf.readByte()))
                .consumerMainThread(C2SToggleIrStrobePacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SToggleHeadsetPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                })
                .decoder(buf -> new C2SToggleHeadsetPacket())
                .consumerMainThread(C2SToggleHeadsetPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SToggleGogglesPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                })
                .decoder(buf -> new C2SToggleGogglesPacket())
                .consumerMainThread(C2SToggleGogglesPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SToggleVisorPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                })
                .decoder(buf -> new C2SToggleVisorPacket())
                .consumerMainThread(C2SToggleVisorPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SToggleCounterweightPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> buf.writeInt(msg.mode()))
                .decoder(buf -> new C2SToggleCounterweightPacket(buf.readInt()))
                .consumerMainThread(C2SToggleCounterweightPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SToggleCameraPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                })
                .decoder(buf -> new C2SToggleCameraPacket())
                .consumerMainThread(C2SToggleCameraPacket::handle)
                .add();

        CHANNEL.messageBuilder(S2CHeadshotFlinchPacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeBoolean(msg.helmetProtected());
                    buf.writeInt(msg.hitSideSign());
                    buf.writeBoolean(msg.triggerFlinch());
                    buf.writeBoolean(msg.triggerHurtFlash());
                })
                .decoder(buf -> new S2CHeadshotFlinchPacket(
                        buf.readBoolean(),
                        buf.readInt(),
                        buf.readBoolean(),
                        buf.readBoolean()
                ))
                .consumerMainThread(S2CHeadshotFlinchPacket::handle)
                .add();

        CHANNEL.messageBuilder(S2COpenLinkedDummyScreenPacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.entityId());
                    msg.config().writeToBuf(buf);
                    buf.writeItem(msg.helmet());
                    buf.writeItem(msg.carrier());
                    buf.writeItem(msg.rig());
                })
                .decoder(buf -> new S2COpenLinkedDummyScreenPacket(
                        buf.readInt(),
                        LinkedDummyConfig.readFromBuf(buf),
                        buf.readItem(),
                        buf.readItem(),
                        buf.readItem()
                ))
                .consumerMainThread(S2COpenLinkedDummyScreenPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SSaveLinkedDummyConfigPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.entityId());
                    buf.writeBoolean(msg.mainHand());
                    msg.config().writeToBuf(buf);
                })
                .decoder(buf -> new C2SSaveLinkedDummyConfigPacket(
                        buf.readInt(), buf.readBoolean(), LinkedDummyConfig.readFromBuf(buf)))
                .consumerMainThread(C2SSaveLinkedDummyConfigPacket::handle)
                .add();

        CHANNEL.messageBuilder(S2CLinkedBlockedMaskPacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> buf.writeInt(msg.mask()))
                .decoder(buf -> new S2CLinkedBlockedMaskPacket(buf.readInt()))
                .consumerMainThread(S2CLinkedBlockedMaskPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SDummyGearActionPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.entityId());
                    buf.writeInt(msg.slotIndex());
                })
                .decoder(buf -> new C2SDummyGearActionPacket(buf.readInt(), buf.readInt()))
                .consumerMainThread(C2SDummyGearActionPacket::handle)
                .add();

        CHANNEL.messageBuilder(S2CDummyGearUpdatePacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.entityId());
                    buf.writeItem(msg.helmet());
                    buf.writeItem(msg.carrier());
                    buf.writeItem(msg.rig());
                })
                .decoder(buf -> new S2CDummyGearUpdatePacket(
                        buf.readInt(),
                        buf.readItem(),
                        buf.readItem(),
                        buf.readItem()
                ))
                .consumerMainThread(S2CDummyGearUpdatePacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SRefitHelmetPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.containerId());
                    buf.writeInt(msg.targetSlot());
                    buf.writeInt(msg.playerInvSlot());
                })
                .decoder(buf -> new C2SRefitHelmetPacket(buf.readInt(), buf.readInt(), buf.readInt()))
                .consumerMainThread(C2SRefitHelmetPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SEquipHeldHelmetPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> buf.writeInt(msg.containerId()))
                .decoder(buf -> new C2SEquipHeldHelmetPacket(buf.readInt()))
                .consumerMainThread(C2SEquipHeldHelmetPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SEquipHeldArmorPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> buf.writeInt(msg.containerId()))
                .decoder(buf -> new C2SEquipHeldArmorPacket(buf.readInt()))
                .consumerMainThread(C2SEquipHeldArmorPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SQuickTransferPouchPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.containerId());
                    buf.writeByte(msg.group());
                    buf.writeInt(msg.slotIndex());
                    buf.writeBoolean(msg.isRemove());
                })
                .decoder(buf -> new C2SQuickTransferPouchPacket(
                        buf.readInt(), buf.readByte(), buf.readInt(), buf.readBoolean()))
                .consumerMainThread(C2SQuickTransferPouchPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SWorkbenchCraftPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.containerId());
                    buf.writeResourceLocation(msg.recipeId());
                    buf.writeVarInt(msg.batchCount());
                })
                .decoder(buf -> new C2SWorkbenchCraftPacket(
                        buf.readInt(),
                        buf.readResourceLocation(),
                        buf.readVarInt()
                ))
                .consumerMainThread(C2SWorkbenchCraftPacket::handle)
                .add();

        CHANNEL.messageBuilder(S2CWorkbenchFeedbackPacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.containerId());
                    buf.writeVarInt(msg.craftedCount());
                    buf.writeBoolean(msg.success());
                })
                .decoder(buf -> new S2CWorkbenchFeedbackPacket(
                        buf.readInt(),
                        buf.readVarInt(),
                        buf.readBoolean()
                ))
                .consumerMainThread(S2CWorkbenchFeedbackPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SWorkbenchPreviewPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.containerId());
                    buf.writeBoolean(msg.hasRecipe());
                    if (msg.hasRecipe()) {
                        buf.writeResourceLocation(msg.recipeId());
                    }
                    buf.writeFloat(msg.yaw());
                    buf.writeFloat(msg.pitch());
                })
                .decoder(buf -> {
                    int cid = buf.readInt();
                    boolean has = buf.readBoolean();
                    ResourceLocation id = has ? buf.readResourceLocation() : EMPTY_PREVIEW_ID;
                    return new C2SWorkbenchPreviewPacket(cid, has, id, buf.readFloat(), buf.readFloat());
                })
                .consumerMainThread(C2SWorkbenchPreviewPacket::handle)
                .add();

        CHANNEL.messageBuilder(S2CWorkbenchPreviewPacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeBlockPos(msg.pos());
                    buf.writeItem(msg.stack());
                    buf.writeFloat(msg.yaw());
                    buf.writeFloat(msg.pitch());
                    buf.writeBoolean(msg.craftPulse());
                })
                .decoder(buf -> new S2CWorkbenchPreviewPacket(
                        buf.readBlockPos(),
                        buf.readItem(),
                        buf.readFloat(),
                        buf.readFloat(),
                        buf.readBoolean()
                ))
                .consumerMainThread(S2CWorkbenchPreviewPacket::handle)
                .add();

        com.taczbastion.blast.BlastNetwork.register(CHANNEL, () -> packetId++);
    }

    public static void sendLinkedBlockedMask(ServerPlayer player, int mask) {
        CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CLinkedBlockedMaskPacket(mask)
        );
    }

    public static void sendOpenLinkedDummyScreen(
            ServerPlayer player,
            int entityId,
            LinkedDummyConfig config,
            ItemStack helmet,
            ItemStack carrier,
            ItemStack rig
    ) {
        CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2COpenLinkedDummyScreenPacket(entityId, config, helmet.copy(), carrier.copy(), rig.copy())
        );
    }

    public static void sendDummyGearUpdate(
            ServerPlayer player,
            int entityId,
            ItemStack helmet,
            ItemStack carrier,
            ItemStack rig
    ) {
        CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CDummyGearUpdatePacket(entityId, helmet.copy(), carrier.copy(), rig.copy())
        );
    }

    public static void sendHeadshotFlinch(
            ServerPlayer player,
            boolean helmetProtected,
            int hitSideSign,
            boolean triggerFlinch,
            boolean triggerHurtFlash
    ) {
        CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CHeadshotFlinchPacket(helmetProtected, hitSideSign, triggerFlinch, triggerHurtFlash)
        );
    }

    public static void syncCarrierToClient(
            ServerPlayer player,
            int containerId,
            BaseHeldItemMenu.ContainerTarget target,
            ItemStack stack
    ) {
        CompoundTag tag = stack.hasTag() ? stack.getTag().copy() : new CompoundTag();
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new S2CSyncCarrierStackPacket(containerId, target, tag));
    }

    public static void syncToTrackingAndSelf(ServerPlayer player) {
        boolean enabled = ArmorVisibilityState.isTacticalDisplayEnabled(player);
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new S2CSyncArmorDisplayPacket(player.getId(), enabled));
    }

    public static void syncTargetToWatcher(ServerPlayer target, ServerPlayer watcher) {
        boolean enabled = ArmorVisibilityState.isTacticalDisplayEnabled(target);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher),
                new S2CSyncArmorDisplayPacket(target.getId(), enabled));
    }

    public record C2SToggleArmorDisplayPacket(boolean enabled) {
        private static void handle(C2SToggleArmorDisplayPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                ArmorVisibilityState.setServerDisplayEnabled(sender, msg.enabled());
                syncToTrackingAndSelf(sender);
            }
            ctx.setPacketHandled(true);
        }
    }

    public record S2CSyncArmorDisplayPacket(int entityId, boolean enabled) {
        private static void handle(S2CSyncArmorDisplayPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.BastionClientPacketHandlers.handleSyncArmorDisplay(
                            msg.entityId(), msg.enabled()));
            ctx.setPacketHandled(true);
        }
    }

    /**
     * 战术改装界面 C2S 数据包：一键从玩家背包为当前打开的防弹衣装配/更换/卸下插板或 6B45 模块配件。
     * targetCategory: 0=前插板, 1=后插板, 2=6B45护肩组件, 3=6B45护裆组件
     * playerInvSlot: -1 表示仅卸下归还背包；>=0 表示与背包该格位交换装配
     */
    public record C2SRefitCarrierPacket(int containerId, int targetCategory, int playerInvSlot, boolean animated) {
        public C2SRefitCarrierPacket(int containerId, int targetCategory, int playerInvSlot) {
            this(containerId, targetCategory, playerInvSlot, false);
        }

        public static final int CAT_FRONT_PLATE = 0;
        public static final int CAT_BACK_PLATE = 1;
        public static final int CAT_SHOULDER_LEFT_MODULE = 2;
        public static final int CAT_GROIN_MODULE = 3;
        public static final int CAT_SHOULDER_RIGHT_MODULE = 4;
        public static final int CAT_FLAG_PATCH = 5;

        private static void handle(C2SRefitCarrierPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (isInteractivePlayer(player) && player.containerMenu instanceof PlateCarrierMenu menu
                    && menu.containerId == msg.containerId() && menu.stillValid(player)) {
                RefitPacketHandlers.applyCarrierRefit(player, menu, msg.targetCategory(), msg.playerInvSlot(), msg.animated());
            }
            ctx.setPacketHandled(true);
        }
    }

    /**
     * 服务端 -> 客户端即时同步防弹衣/弹挂的最新 NBT，确保 3D 改装界面与随身口袋零延迟刷新
     */
    public record S2CSyncCarrierStackPacket(int containerId, BaseHeldItemMenu.ContainerTarget target, CompoundTag tag) {
        private static void handle(S2CSyncCarrierStackPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.BastionClientPacketHandlers.handleSyncCarrierStack(
                            msg.target(), msg.tag()));
            ctx.setPacketHandled(true);
        }
    }

    /**
     * 长按 B 轮盘选择打开已穿戴的弹挂携行袋、防弹衣改装或头盔改装界面
     */
    public record C2SOpenPouchMenuPacket(BaseHeldItemMenu.ContainerTarget target) {
        private static void handle(C2SOpenPouchMenuPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (isInteractivePlayer(player)) {
                switch (msg.target()) {
                    case EQUIPPED_CHEST_RIG -> {
                        ItemStack rig = ArmorSlotHelper.getEquippedChestRig(player);
                        if (rig.getItem() instanceof ChestRigItem) {
                            NetworkHooks.openScreen(
                                    player,
                                    new SimpleMenuProvider(
                                            (id, inv, p) -> new ChestRigMenu(id, inv, BaseHeldItemMenu.ContainerTarget.EQUIPPED_CHEST_RIG),
                                            rig.getHoverName()
                                    ),
                                    buf -> buf.writeEnum(BaseHeldItemMenu.ContainerTarget.EQUIPPED_CHEST_RIG)
                            );
                        }
                    }
                    case EQUIPPED_CARRIER -> {
                        ItemStack carrier = ArmorSlotHelper.getEquippedCarrier(player);
                        if (carrier.getItem() instanceof PlateCarrierItem pc
                                && (pc.supportsPlates() || pc.supportsModules()
                                        || pc.getPouchSlots() > 0 || pc.getBackpackSlots() > 0)) {
                            NetworkHooks.openScreen(
                                    player,
                                    new SimpleMenuProvider(
                                            (id, inv, p) -> new PlateCarrierMenu(id, inv, BaseHeldItemMenu.ContainerTarget.EQUIPPED_CARRIER),
                                            carrier.getHoverName()
                                    ),
                                    buf -> buf.writeEnum(BaseHeldItemMenu.ContainerTarget.EQUIPPED_CARRIER)
                            );
                        }
                    }
                    case EQUIPPED_HELMET -> {
                        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
                        if (helmet.getItem() instanceof TacticalHelmetItem th && th.supportsRefit()) {
                            NetworkHooks.openScreen(
                                    player,
                                    new SimpleMenuProvider(
                                            (id, inv, p) -> new HelmetMenu(id, inv, BaseHeldItemMenu.ContainerTarget.EQUIPPED_HELMET),
                                            helmet.getHoverName()
                                    ),
                                    buf -> buf.writeEnum(BaseHeldItemMenu.ContainerTarget.EQUIPPED_HELMET)
                            );
                        }
                    }
                    default -> {
                    }
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2SToggleHelmetNvgPacket() {
        public static void handle(C2SToggleHelmetNvgPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (isInteractivePlayer(player)) {
                ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
                if (helmet.getItem() instanceof TacticalHelmetItem
                        && HelmetStorage.getEquippedNvgKey(helmet) != null) {
                    boolean next = !HelmetStorage.isNvgActive(helmet);
                    HelmetStorage.setNvgActive(helmet, next);
                    ArmorSlotHelper.saveEquippedHelmet(player, helmet);
                    // 仅向周围玩家广播 3D 翻折音效（本地玩家已在客户端即时播放）
                    player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
                            next ? ModSounds.NVG_FLIP_DOWN.get() : ModSounds.NVG_FLIP_UP.get(),
                            SoundSource.PLAYERS, 0.70F, 1.0F);
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2SToggleHelmetTaskLightPacket(boolean useBlockFallback, int targetMask, int modeOverride) {
        public static void handle(C2SToggleHelmetTaskLightPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (isInteractivePlayer(player)) {
                ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
                boolean hasValidTaskLight = helmet.getItem() instanceof TacticalHelmetItem th
                        && th.supportsRailModules()
                        && HelmetStorage.hasTaskLight(helmet);
                if (msg.useBlockFallback() && hasValidTaskLight) {
                    TaskLightBlockManager.setFallbackEnabled(player.getUUID(), true);
                } else {
                    TaskLightBlockManager.setFallbackEnabled(player.getUUID(), false);
                    TaskLightBlockManager.clearPlayerLight(player.getUUID());
                }
                if (hasValidTaskLight) {
                    boolean targetLeft = (msg.targetMask() & 1) != 0 && HelmetStorage.hasLeftTaskLight(helmet);
                    boolean targetRight = (msg.targetMask() & 2) != 0 && HelmetStorage.hasRightTaskLight(helmet);
                    boolean anyOnAfter = false;
                    if (msg.modeOverride() >= 0) {
                        if (targetLeft) {
                            HelmetStorage.setRailTaskLightMode(helmet, false, msg.modeOverride());
                            HelmetStorage.setRailTaskLightActive(helmet, false, true);
                        }
                        if (targetRight) {
                            HelmetStorage.setRailTaskLightMode(helmet, true, msg.modeOverride());
                            HelmetStorage.setRailTaskLightActive(helmet, true, true);
                        }
                        anyOnAfter = true;
                    } else if (targetLeft && targetRight) {
                        boolean next = !HelmetStorage.isTaskLightActive(helmet);
                        HelmetStorage.setRailTaskLightActive(helmet, false, next);
                        HelmetStorage.setRailTaskLightActive(helmet, true, next);
                        anyOnAfter = next;
                    } else if (targetLeft) {
                        boolean next = !HelmetStorage.isRailTaskLightActive(helmet, false);
                        HelmetStorage.setRailTaskLightActive(helmet, false, next);
                        anyOnAfter = next;
                    } else if (targetRight) {
                        boolean next = !HelmetStorage.isRailTaskLightActive(helmet, true);
                        HelmetStorage.setRailTaskLightActive(helmet, true, next);
                        anyOnAfter = next;
                    }
                    ArmorSlotHelper.saveEquippedHelmet(player, helmet);
                    if (!HelmetStorage.isTaskLightActive(helmet)) {
                        TaskLightBlockManager.clearPlayerLight(player.getUUID());
                    }
                    player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
                            ModSounds.HELMET_SWITCH_CLICK.get(), SoundSource.PLAYERS, 0.54F, anyOnAfter ? 1.06F : 0.92F);
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2SToggleIrStrobePacket(int modeOverride) {
        public static void handle(C2SToggleIrStrobePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (isInteractivePlayer(player)) {
                ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
                if (helmet.getItem() instanceof TacticalHelmetItem && HelmetStorage.hasIrStrobe(helmet)) {
                    int nextMode = msg.modeOverride() >= 0
                            ? msg.modeOverride()
                            : (HelmetStorage.isIrStrobeActive(helmet)
                                    ? HelmetStorage.IR_STROBE_MODE_OFF
                                    : HelmetStorage.getPreferredIrStrobeMode(helmet));
                    HelmetStorage.setIrStrobeMode(helmet, nextMode);
                    ArmorSlotHelper.saveEquippedHelmet(player, helmet);
                    boolean onAfter = HelmetStorage.isIrStrobeActive(helmet);
                    player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
                            ModSounds.HELMET_SWITCH_CLICK.get(), SoundSource.PLAYERS, 0.52F, onAfter ? 1.10F : 0.90F);
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2SToggleHeadsetPacket() {
        public static void handle(C2SToggleHeadsetPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (isInteractivePlayer(player)) {
                ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
                if (helmet.getItem() instanceof TacticalHelmetItem && HelmetStorage.hasHeadset(helmet)) {
                    boolean next = !HelmetStorage.isHeadsetActive(helmet);
                    HelmetStorage.setHeadsetActive(helmet, next);
                    ArmorSlotHelper.saveEquippedHelmet(player, helmet);
                    player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
                            ModSounds.HELMET_SWITCH_CLICK.get(), SoundSource.PLAYERS, 0.52F, next ? 1.08F : 0.88F);
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2SToggleGogglesPacket() {
        public static void handle(C2SToggleGogglesPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (isInteractivePlayer(player)) {
                ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
                if (helmet.getItem() instanceof TacticalHelmetItem && HelmetStorage.hasGoggles(helmet)) {
                    boolean next = !HelmetStorage.isGogglesDown(helmet);
                    HelmetStorage.setGogglesDown(helmet, next);
                    ArmorSlotHelper.saveEquippedHelmet(player, helmet);
                    player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
                            ModSounds.HELMET_GOGGLES_FLIP.get(), SoundSource.PLAYERS, 0.62F, next ? 0.96F : 1.08F);
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2SToggleVisorPacket() {
        public static void handle(C2SToggleVisorPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (isInteractivePlayer(player)) {
                ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
                if (helmet.getItem() instanceof TacticalHelmetItem th && th.supportsVisor() && HelmetStorage.hasVisor(helmet)) {
                    boolean next = !HelmetStorage.isVisorDown(helmet);
                    HelmetStorage.setVisorDown(helmet, next);
                    ArmorSlotHelper.saveEquippedHelmet(player, helmet);
                    player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
                            ModSounds.HELMET_VISOR_FLIP.get(), SoundSource.PLAYERS, 0.68F, next ? 0.94F : 1.08F);
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2SToggleCounterweightPacket(int mode) {
        public static void handle(C2SToggleCounterweightPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (isInteractivePlayer(player)) {
                ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
                if (helmet.getItem() instanceof TacticalHelmetItem
                        && HelmetStorage.hasCounterweight(helmet)
                        && HelmetStorage.hasBattery(HelmetStorage.getModule(helmet, HelmetStorage.SLOT_COUNTERWEIGHT))) {
                    int cur = HelmetStorage.getCounterweightMode(helmet);
                    int next = (msg.mode() >= 0 && msg.mode() <= HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF)
                            ? msg.mode()
                            : (cur == HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF
                                    ? HelmetStorage.getPreferredCounterweightMode(helmet)
                                    : HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF);
                    HelmetStorage.setCounterweightMode(helmet, next);
                    ArmorSlotHelper.saveEquippedHelmet(player, helmet);
                    float cwPitch = next == HelmetStorage.COUNTERWEIGHT_MODE_BOOST ? 1.06F
                            : (next == HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED ? 0.94F : 0.80F);
                    player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
                            ModSounds.HELMET_SWITCH_CLICK.get(), SoundSource.PLAYERS, 0.55F, cwPitch);
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2SToggleCameraPacket() {
        public static void handle(C2SToggleCameraPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (isInteractivePlayer(player)) {
                ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
                if (helmet.getItem() instanceof TacticalHelmetItem && HelmetStorage.hasCamera(helmet)) {
                    boolean next = !HelmetStorage.isCameraActive(helmet);
                    HelmetStorage.setCameraActive(helmet, next);
                    ArmorSlotHelper.saveEquippedHelmet(player, helmet);
                    player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
                            ModSounds.HELMET_SWITCH_CLICK.get(), SoundSource.PLAYERS, 0.54F, next ? 1.10F : 0.90F);
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record S2CHeadshotFlinchPacket(
            boolean helmetProtected,
            int hitSideSign,
            boolean triggerFlinch,
            boolean triggerHurtFlash
    ) {
        private static void handle(S2CHeadshotFlinchPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.BastionClientPacketHandlers.handleHeadshotFlinch(
                            msg.helmetProtected(), msg.hitSideSign(), msg.triggerFlinch(), msg.triggerHurtFlash()));
            ctx.setPacketHandled(true);
        }
    }

    public record S2COpenLinkedDummyScreenPacket(
            int entityId,
            LinkedDummyConfig config,
            ItemStack helmet,
            ItemStack carrier,
            ItemStack rig
    ) {
        private static void handle(S2COpenLinkedDummyScreenPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.BastionClientPacketHandlers.handleOpenLinkedDummyScreen(
                            msg.entityId(), msg.config(), msg.helmet(), msg.carrier(), msg.rig()));
            ctx.setPacketHandled(true);
        }
    }

    public record C2SSaveLinkedDummyConfigPacket(int entityId, boolean mainHand, LinkedDummyConfig config) {
        private static void handle(C2SSaveLinkedDummyConfigPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (player != null && player.isAlive() && !player.isSpectator()) {
                LinkedDummyConfig raw = msg.config() != null ? msg.config().clamped() : LinkedDummyConfig.defaults();
                java.util.UUID targetUuid = raw.targetUuid();
                boolean blockedOther = false;
                if (targetUuid != null && !targetUuid.equals(player.getUUID())
                        && !LinkedDummyConfig.canBindOthers(player)) {
                    targetUuid = null;
                    blockedOther = true;
                }
                String targetName = "";
                if (targetUuid != null) {
                    var server = player.getServer();
                    ServerPlayer onlineTarget = server != null ? server.getPlayerList().getPlayer(targetUuid) : null;
                    if (onlineTarget != null) {
                        targetName = onlineTarget.getGameProfile().getName();
                    } else if (targetUuid.equals(player.getUUID())) {
                        targetName = player.getGameProfile().getName();
                    } else {
                        targetName = raw.targetName();
                    }
                }
                LinkedDummyConfig safeCfg = new LinkedDummyConfig(
                        targetUuid,
                        targetName,
                        raw.delayMs(),
                        raw.damageScalePct(),
                        raw.maxDamageCap(),
                        raw.feedbackMode(),
                        raw.nonLethal(),
                        raw.forwardNonGunHits()
                ).clamped();

                if (blockedOther) {
                    player.displayClientMessage(
                            Component.translatable("message.tacz_bnb.linked_dummy.survival_self_only")
                                    .withStyle(ChatFormatting.RED),
                            true
                    );
                }

                if (msg.entityId() >= 0) {
                    if (player.level().getEntity(msg.entityId()) instanceof BallisticDummyEntity dummy
                            && dummy.isLinkedMode()
                            && dummy.distanceToSqr(player) <= 64.0
                            && dummy.canConfigureBy(player)) {
                        if (dummy.getOwnerUuid() == null) {
                            dummy.setOwnerUuid(player.getUUID());
                        }
                        dummy.setLinkedConfig(true, safeCfg);
                        player.level().playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(),
                                ModSounds.UI_RADIAL_CONFIRM.get(), SoundSource.PLAYERS, 0.50F, 1.02F);
                    }
                } else {
                    net.minecraft.world.InteractionHand hand = msg.mainHand()
                            ? net.minecraft.world.InteractionHand.MAIN_HAND
                            : net.minecraft.world.InteractionHand.OFF_HAND;
                    ItemStack stack = player.getItemInHand(hand);
                    if (stack.getItem() instanceof LinkedBallisticDummyItem) {
                        stack.getOrCreateTag().put(LinkedDummyConfig.TAG_LINK_CONFIG, safeCfg.toNbt());
                        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                ModSounds.UI_RADIAL_CONFIRM.get(), SoundSource.PLAYERS, 0.50F, 1.02F);
                    }
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record S2CLinkedBlockedMaskPacket(int mask) {
        private static void handle(S2CLinkedBlockedMaskPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.BastionClientPacketHandlers.handleLinkedBlockedMask(msg.mask()));
            ctx.setPacketHandled(true);
        }
    }

    public record C2SDummyGearActionPacket(int entityId, int slotIndex) {
        private static void handle(C2SDummyGearActionPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (player != null && player.isAlive() && !player.isSpectator() && msg.entityId() >= 0
                    && player.level().getEntity(msg.entityId()) instanceof BallisticDummyEntity dummy
                    && dummy.isLinkedMode()
                    && dummy.distanceToSqr(player) <= 64.0
                    && dummy.canModifyGearBy(player)) {
                dummy.handlePanelGearAction(player, msg.slotIndex());
            }
            ctx.setPacketHandled(true);
        }
    }

    public record S2CDummyGearUpdatePacket(int entityId, ItemStack helmet, ItemStack carrier, ItemStack rig) {
        private static void handle(S2CDummyGearUpdatePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.BastionClientPacketHandlers.handleDummyGearUpdate(
                            msg.entityId(), msg.helmet(), msg.carrier(), msg.rig()));
            ctx.setPacketHandled(true);
        }
    }

    /**
     * 头盔改装界面一键装拆包：
     * playerInvSlot >= 0: 将背包指定格物品装入/替换到 targetSlot
     * playerInvSlot == -1: 卸下 targetSlot
     * playerInvSlot == -2: 一键全部卸下
     */
    public record C2SRefitHelmetPacket(int containerId, int targetSlot, int playerInvSlot) {
        private static void handle(C2SRefitHelmetPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (isInteractivePlayer(player) && player.containerMenu instanceof HelmetMenu menu
                    && menu.containerId == msg.containerId() && menu.stillValid(player)) {
                RefitPacketHandlers.applyHelmetRefit(player, menu, msg.targetSlot(), msg.playerInvSlot());
            }
            ctx.setPacketHandled(true);
        }
    }

    public static void sendWorkbenchCraft(int containerId, ResourceLocation recipeId, int batchCount) {
        CHANNEL.sendToServer(new C2SWorkbenchCraftPacket(containerId, recipeId, batchCount));
    }

    public record C2SWorkbenchCraftPacket(int containerId, ResourceLocation recipeId, int batchCount) {
        private static void handle(C2SWorkbenchCraftPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (player != null && player.isAlive() && !player.isSpectator()
                    && player.containerMenu instanceof TacticalWorkbenchMenu menu
                    && menu.containerId == msg.containerId()
                    && menu.stillValid(player)) {
                var level = player.serverLevel();
                var opt = level.getRecipeManager().byKey(msg.recipeId());
                if (opt.isPresent() && opt.get() instanceof TacticalWorkbenchRecipe recipe
                        && recipe.getType() == ModRecipes.WORKBENCH_CRAFTING_TYPE.get()
                        && recipe.station() == menu.getStation()) {
                    int requested = Math.max(1, Math.min(16, msg.batchCount()));
                    int maxCraftable = recipe.maxCraftableBatches(player);
                    int actualBatches = player.isCreative() ? requested : Math.min(requested, maxCraftable);
                    if (actualBatches > 0 && (player.isCreative() || recipe.consumeMaterials(player.getInventory(), actualBatches))) {
                        ItemStack template = recipe.assemble(null, level.registryAccess());
                        int produced = Math.max(1, template.getCount()) * actualBatches;
                        int remaining = produced;
                        int maxPerStack = Math.max(1, template.getMaxStackSize());
                        while (remaining > 0) {
                            int chunk = Math.min(remaining, maxPerStack);
                            ItemStack out = template.copyWithCount(chunk);
                            if (!player.getInventory().add(out)) {
                                player.drop(out, false);
                            }
                            remaining -= chunk;
                        }
                        player.getInventory().setChanged();
                        menu.broadcastChanges();
                        player.inventoryMenu.broadcastChanges();
                        level.playSound(null, menu.getBlockPos(), ModSounds.REFIT_EQUIP.get(),
                                SoundSource.BLOCKS, 0.55F, 1.05F);
                        if (level.getBlockEntity(menu.getBlockPos()) instanceof TacticalWorkbenchBlockEntity be) {
                            be.triggerCraftPulse();
                        }
                        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                                new S2CWorkbenchFeedbackPacket(msg.containerId(), produced, true));
                    } else {
                        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                                new S2CWorkbenchFeedbackPacket(msg.containerId(), 0, false));
                    }
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record S2CWorkbenchFeedbackPacket(int containerId, int craftedCount, boolean success) {
        private static void handle(S2CWorkbenchFeedbackPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.BastionClientPacketHandlers.handleWorkbenchFeedback(
                            msg.containerId(), msg.craftedCount(), msg.success()));
            ctx.setPacketHandled(true);
        }
    }

    public static void sendWorkbenchPreview(int containerId, @Nullable ResourceLocation recipeId, float yaw, float pitch) {
        boolean hasRecipe = recipeId != null;
        CHANNEL.sendToServer(new C2SWorkbenchPreviewPacket(
                containerId,
                hasRecipe,
                hasRecipe ? recipeId : EMPTY_PREVIEW_ID,
                yaw,
                pitch
        ));
    }

    public static void broadcastWorkbenchPreview(Level level, BlockPos pos, ItemStack stack,
                                                 float yaw, float pitch, boolean craftPulse) {
        if (!level.isClientSide()) {
            CHANNEL.send(
                    PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(pos)),
                    new S2CWorkbenchPreviewPacket(pos, stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1), yaw, pitch, craftPulse)
            );
        }
    }

    public record C2SWorkbenchPreviewPacket(int containerId, boolean hasRecipe, ResourceLocation recipeId, float yaw, float pitch) {
        private static void handle(C2SWorkbenchPreviewPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer player = ctx.getSender();
            if (player != null && player.isAlive() && !player.isSpectator()
                    && player.containerMenu instanceof TacticalWorkbenchMenu menu
                    && menu.containerId == msg.containerId()
                    && menu.stillValid(player)) {
                var level = player.serverLevel();
                if (level.getBlockEntity(menu.getBlockPos()) instanceof TacticalWorkbenchBlockEntity be) {
                    float safeYaw = Float.isFinite(msg.yaw()) ? msg.yaw() : -22.0F;
                    float safePitch = Float.isFinite(msg.pitch()) ? Math.max(-55.0F, Math.min(65.0F, msg.pitch())) : 0.0F;
                    if (!msg.hasRecipe()) {
                        be.clearPreviewIfOwner(player.getUUID());
                    } else {
                        long now = Util.getMillis();
                        Long prev = LAST_PREVIEW_MS.get(player.getUUID());
                        if (prev != null && (now - prev) < 50L) {
                            ctx.setPacketHandled(true);
                            return;
                        }
                        if (LAST_PREVIEW_MS.size() > 256) {
                            LAST_PREVIEW_MS.clear();
                        }
                        LAST_PREVIEW_MS.put(player.getUUID(), now);
                        var opt = level.getRecipeManager().byKey(msg.recipeId());
                        if (opt.isPresent() && opt.get() instanceof TacticalWorkbenchRecipe recipe
                                && recipe.getType() == ModRecipes.WORKBENCH_CRAFTING_TYPE.get()
                                && recipe.station() == menu.getStation()) {
                            ItemStack template = recipe.resultTemplate();
                            be.updatePreviewFromPlayer(player.getUUID(), template, safeYaw, safePitch);
                        }
                    }
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record S2CWorkbenchPreviewPacket(BlockPos pos, ItemStack stack, float yaw, float pitch, boolean craftPulse) {
        private static void handle(S2CWorkbenchPreviewPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.BastionClientPacketHandlers.handleWorkbenchPreview(
                            msg.pos(), msg.stack(), msg.yaw(), msg.pitch(), msg.craftPulse()));
            ctx.setPacketHandled(true);
        }
    }

    public static void sendEquipHeldHelmet(int containerId) {
        CHANNEL.sendToServer(new C2SEquipHeldHelmetPacket(containerId));
    }

    public static void sendEquipHeldArmor(int containerId) {
        CHANNEL.sendToServer(new C2SEquipHeldArmorPacket(containerId));
    }

    public static void sendQuickTransferPouch(int containerId, byte group, int slotIndex, boolean isRemove) {
        CHANNEL.sendToServer(new C2SQuickTransferPouchPacket(containerId, group, slotIndex, isRemove));
    }

    public record C2SEquipHeldHelmetPacket(int containerId) {
        private static void handle(C2SEquipHeldHelmetPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            if (sender != null && sender.isAlive() && !sender.isSpectator()
                    && sender.containerMenu instanceof HelmetMenu menu
                    && menu.containerId == msg.containerId()
                    && menu.stillValid(sender)) {
                RefitPacketHandlers.equipHeldHelmetFromMenu(sender, menu);
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2SEquipHeldArmorPacket(int containerId) {
        private static void handle(C2SEquipHeldArmorPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            if (sender != null && sender.isAlive() && !sender.isSpectator()
                    && sender.containerMenu != null
                    && sender.containerMenu.containerId == msg.containerId()
                    && sender.containerMenu.stillValid(sender)) {
                if (sender.containerMenu instanceof PlateCarrierMenu pcm) {
                    RefitPacketHandlers.equipHeldCarrierFromMenu(sender, pcm);
                } else if (sender.containerMenu instanceof ChestRigMenu crm) {
                    RefitPacketHandlers.equipHeldChestRigFromMenu(sender, crm);
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    /**
     * 实景微抽屉一键存取袋内物品 / 弹挂魔术贴章：
     * isRemove = true  -> slotIndex 为容器槽位索引，退回玩家背包
     * isRemove = false -> slotIndex 为玩家背包索引（0..35），装入对应分组首个匹配/空槽位
     */
    public record C2SQuickTransferPouchPacket(int containerId, byte group, int slotIndex, boolean isRemove) {
        public static final byte GROUP_CARRIER_POUCH = 0;
        public static final byte GROUP_CARRIER_BACKPACK = 1;
        public static final byte GROUP_RIG_MAG = 2;
        public static final byte GROUP_RIG_UTILITY = 3;
        public static final byte GROUP_RIG_PATCH = 4;

        private static void handle(C2SQuickTransferPouchPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            if (sender != null && sender.isAlive() && !sender.isSpectator()
                    && sender.containerMenu != null
                    && sender.containerMenu.containerId == msg.containerId()
                    && sender.containerMenu.stillValid(sender)) {
                RefitPacketHandlers.handleQuickTransferPouch(sender, msg.group(), msg.slotIndex(), msg.isRemove());
            }
            ctx.setPacketHandled(true);
        }
    }
}
