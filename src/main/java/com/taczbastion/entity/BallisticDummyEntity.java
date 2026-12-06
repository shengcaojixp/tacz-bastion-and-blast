package com.taczbastion.entity;

import com.taczbastion.armor.TaskLightBlockManager;
import com.taczbastion.combat.BlastDamageHandler;
import com.taczbastion.compat.CuriosCompat;
import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.network.BastionNetwork;
import com.taczbastion.registry.ModItems;
import com.taczbastion.registry.ModSounds;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * 弹道测试人偶靶子实体：
 * 1. 支持 Curios 槽位，可直接给假人穿戴战术头盔、防弹衣（含插板）和弹挂；
 * 2. 受到子弹或近战攻击时触发阻尼回弹受击动画，且不会被打死或击飞；
 * 3. Shift+左键可直接回收成物品。
 */
public class BallisticDummyEntity extends LivingEntity {
    // 用于同步受击动画与外观显示的数据键（客户端渲染和服务端保持同步）
    private static final EntityDataAccessor<Integer> DATA_HIT_SEQ =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_LAST_HEADSHOT =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_HAS_HELMET =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.BOOLEAN);
    // 0=无防弹衣, 1=轻量沙色背心(JPC), 2=重装橄榄绿防弹衣(6B45)
    private static final EntityDataAccessor<String> DATA_CARRIER_MODEL_KEY =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_HAS_RIG =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.BOOLEAN);
    // 压缩位域同步视觉状态：bits0..8=正面战损, bits9..17=背面战损, bits18..23=头盔战损, bit24=前板鼓包, bit25=后板鼓包
    private static final EntityDataAccessor<Integer> DATA_VISUAL_STATE =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.INT);
    // bits0..3=防弹衣弹匣袋填充掩码, bits4..9=弹挂携行袋填充掩码
    private static final EntityDataAccessor<Integer> DATA_POUCH_STATE =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<CompoundTag> DATA_HIT_DECALS =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<String> DATA_FLAG_PATCH_KEY =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_LEFT_SHOULDER_KEY =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_RIGHT_SHOULDER_KEY =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_GROIN_KEY =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<ItemStack> DATA_HELMET_STACK =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Boolean> DATA_LINKED_MODE =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<String> DATA_LINKED_TARGET_NAME =
            SynchedEntityData.defineId(BallisticDummyEntity.class, EntityDataSerializers.STRING);

    private static final String[] GEAR_SLOTS = {"tactical_helmet", "plate_carrier", "chest_rig"};

    // 客户端受击动画状态（仅在渲染端使用）
    private int lastSeenHitSeq = 0;
    public long clientLastHitGameTime = -100L;
    public boolean clientLastHeadshot = false;
    private boolean pendingHeadshotFlag = false;
    private boolean initialGearSynced = false;

    // 痛感链接模式状态（服务端持久化 + 延迟反馈队列）
    @Nullable
    private UUID ownerUuid;
    private boolean linkedMode = false;
    private LinkedDummyConfig linkConfig = LinkedDummyConfig.defaults();
    private final List<PendingLinkedHit> pendingLinkedHits = new ArrayList<>();

    private record PendingLinkedHit(
            long triggerAtMs,
            float damage,
            boolean isHeadshot,
            boolean helmetProtected,
            int hitSideSign,
            String hitPartKey
    ) {
    }

    public BallisticDummyEntity(EntityType<? extends LivingEntity> type, Level level) {
        super(type, level);
        this.setMaxUpStep(0.0f);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return LivingEntity.createLivingAttributes()
                .add(Attributes.MAX_HEALTH, 1000.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.MOVEMENT_SPEED, 0.0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_HIT_SEQ, 0);
        this.entityData.define(DATA_LAST_HEADSHOT, false);
        this.entityData.define(DATA_HAS_HELMET, false);
        this.entityData.define(DATA_CARRIER_MODEL_KEY, "");
        this.entityData.define(DATA_HAS_RIG, false);
        this.entityData.define(DATA_VISUAL_STATE, 0);
        this.entityData.define(DATA_POUCH_STATE, 0);
        this.entityData.define(DATA_HIT_DECALS, new CompoundTag());
        this.entityData.define(DATA_FLAG_PATCH_KEY, "");
        this.entityData.define(DATA_LEFT_SHOULDER_KEY, "");
        this.entityData.define(DATA_RIGHT_SHOULDER_KEY, "");
        this.entityData.define(DATA_GROIN_KEY, "");
        this.entityData.define(DATA_HELMET_STACK, ItemStack.EMPTY);
        this.entityData.define(DATA_LINKED_MODE, false);
        this.entityData.define(DATA_LINKED_TARGET_NAME, "");
    }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions dimensions) {
        // 对齐假人头部眼位中心（模型 Y=29.3px * 0.95 / 16 ≈ 1.74m），避免默认眼高过低把脖子算成爆头
        return 1.74f;
    }

    public void markNextHitHeadshot(boolean headshot) {
        this.pendingHeadshotFlag = headshot;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            int seq = this.entityData.get(DATA_HIT_SEQ);
            if (seq != lastSeenHitSeq) {
                lastSeenHitSeq = seq;
                clientLastHitGameTime = this.level().getGameTime();
                clientLastHeadshot = this.entityData.get(DATA_LAST_HEADSHOT);
            }
        } else {
            if (!initialGearSynced || this.tickCount % 20 == 0) {
                boolean firstSync = !initialGearSynced;
                ServerPlayer linkedTarget = null;
                if (firstSync && this.linkedMode && this.linkConfig.targetUuid() != null && this.getServer() != null) {
                    linkedTarget = this.getServer().getPlayerList().getPlayer(this.linkConfig.targetUuid());
                    if (linkedTarget != null) {
                        dropConflictingDummyGear(linkedTarget);
                    }
                }
                if (this.linkedMode && this.linkConfig.hasTarget()
                        && !isForeignBindingStillAllowed(this.getServer(), this.linkConfig.targetUuid())) {
                    setLinkedConfig(true, this.linkConfig.withoutTarget());
                    this.pendingLinkedHits.clear();
                    linkedTarget = null;
                }
                // 区块/存档重载后 ForgeCaps 会同步还原 Curios 装备，首 tick 立即刷新 SynchedEntityData 给客户端
                syncEquippedGearFlags();
                LinkedDummyTracker.register(this);
                if (linkedTarget != null) {
                    LinkedDummyTracker.syncBlockedMaskForPlayer(linkedTarget);
                }
                initialGearSynced = true;
            }
            if (this.tickCount % 10 == 0) {
                TaskLightBlockManager.updateDummyLight(this);
            }
            if (this.linkedMode && !this.pendingLinkedHits.isEmpty()) {
                processPendingLinkedHits();
            }
        }
    }

    public boolean isLinkedMode() {
        return this.level().isClientSide ? this.entityData.get(DATA_LINKED_MODE) : this.linkedMode;
    }

    public String getLinkedTargetName() {
        return this.level().isClientSide ? this.entityData.get(DATA_LINKED_TARGET_NAME) : this.linkConfig.targetName();
    }

    public LinkedDummyConfig getLinkConfig() {
        return this.linkConfig;
    }

    @Nullable
    public UUID getOwnerUuid() {
        return this.ownerUuid;
    }

    public void setOwnerUuid(@Nullable UUID ownerUuid) {
        this.ownerUuid = ownerUuid;
    }

    public boolean canConfigureBy(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        return this.ownerUuid == null || this.ownerUuid.equals(player.getUUID()) || player.hasPermissions(2);
    }

    public boolean canModifyGearBy(ServerPlayer player) {
        if (canConfigureBy(player)) {
            return true;
        }
        return this.linkedMode && this.linkConfig.targetUuid() != null
                && this.linkConfig.targetUuid().equals(player.getUUID());
    }

    private boolean isForeignBindingStillAllowed(@Nullable MinecraftServer server, @Nullable UUID targetUuid) {
        if (targetUuid == null) {
            return true;
        }
        if (this.ownerUuid != null && this.ownerUuid.equals(targetUuid)) {
            return true;
        }
        if (this.ownerUuid == null || server == null) {
            return false;
        }
        ServerPlayer owner = server.getPlayerList().getPlayer(this.ownerUuid);
        return LinkedDummyConfig.canBindOthers(owner);
    }

    public void setLinkedConfig(boolean linked, LinkedDummyConfig config) {
        java.util.UUID oldTarget = this.linkConfig.targetUuid();
        this.linkedMode = linked;
        this.linkConfig = config != null ? config.clamped() : LinkedDummyConfig.defaults();
        if (!this.level().isClientSide) {
            this.entityData.set(DATA_LINKED_MODE, this.linkedMode);
            this.entityData.set(DATA_LINKED_TARGET_NAME, this.linkConfig.targetName());
            LinkedDummyTracker.register(this);

            java.util.UUID newTarget = this.linkConfig.targetUuid();
            MinecraftServer server = this.getServer();
            if (linked && newTarget != null && server != null) {
                ServerPlayer target = server.getPlayerList().getPlayer(newTarget);
                if (target != null) {
                    dropConflictingDummyGear(target);
                }
            }
            if (oldTarget != null && !oldTarget.equals(newTarget)) {
                LinkedDummyTracker.syncBlockedMaskByUuid(server, oldTarget);
            }
            if (newTarget != null) {
                LinkedDummyTracker.syncBlockedMaskByUuid(server, newTarget);
            }
        }
    }

    private void dropConflictingDummyGear(ServerPlayer target) {
        boolean droppedAny = false;
        for (String slotId : GEAR_SLOTS) {
            boolean dummyHas = !LinkedDummyTracker.getGearInSlot(this, slotId).isEmpty();
            boolean playerHas = !LinkedDummyTracker.getGearInSlot(target, slotId).isEmpty();
            boolean otherDummyHas = LinkedDummyTracker.findBoundDummyWithSlot(
                    target.getUUID(), slotId, this.getUUID()) != null;
            if (dummyHas && (playerHas || otherDummyHas)) {
                ItemStack existing = CuriosCompat.isLoaded()
                        ? CuriosCompat.getCurioStack(this, slotId, st -> true)
                        : ItemStack.EMPTY;
                if (!existing.isEmpty()) {
                    this.spawnAtLocation(existing.copy());
                    CuriosCompat.setCurioStack(this, slotId, ItemStack.EMPTY);
                    droppedAny = true;
                } else {
                    EquipmentSlot vanillaSlot = ArmorSlotHelper.SLOT_HELMET.equals(slotId)
                            ? EquipmentSlot.HEAD : EquipmentSlot.CHEST;
                    ItemStack v = getItemBySlot(vanillaSlot);
                    if (!v.isEmpty()) {
                        this.spawnAtLocation(v.copy());
                        setItemSlot(vanillaSlot, ItemStack.EMPTY);
                        droppedAny = true;
                    }
                }
            }
        }
        if (droppedAny) {
            syncEquippedGearFlags();
            target.displayClientMessage(
                    Component.translatable("message.tacz_bnb.linked_dummy.conflict_dropped")
                            .withStyle(ChatFormatting.YELLOW),
                    false
            );
        }
    }

    public void scheduleLinkedHitFeedback(
            float finalDamage,
            boolean isHeadshot,
            boolean helmetProtected,
            int hitSideSign,
            String hitPartKey
    ) {
        if (this.level().isClientSide || !this.linkedMode || !this.linkConfig.hasTarget()) {
            return;
        }
        long triggerAt = System.currentTimeMillis() + Math.max(0, this.linkConfig.delayMs());
        PendingLinkedHit hit = new PendingLinkedHit(
                triggerAt, finalDamage, isHeadshot, helmetProtected, hitSideSign, hitPartKey);
        if (this.linkConfig.delayMs() <= 0) {
            deliverLinkedHitFeedback(hit);
        } else {
            this.pendingLinkedHits.add(hit);
        }
    }

    private void processPendingLinkedHits() {
        long now = System.currentTimeMillis();
        Iterator<PendingLinkedHit> it = this.pendingLinkedHits.iterator();
        while (it.hasNext()) {
            PendingLinkedHit hit = it.next();
            if (hit.triggerAtMs() <= now) {
                it.remove();
                deliverLinkedHitFeedback(hit);
            }
        }
    }

    private void deliverLinkedHitFeedback(PendingLinkedHit hit) {
        MinecraftServer server = this.getServer();
        if (server == null || this.linkConfig.targetUuid() == null) {
            return;
        }
        ServerPlayer target = server.getPlayerList().getPlayer(this.linkConfig.targetUuid());
        if (target == null || !target.isAlive()) {
            return;
        }
        if (!isForeignBindingStillAllowed(server, target.getUUID())) {
            setLinkedConfig(true, this.linkConfig.withoutTarget());
            this.pendingLinkedHits.clear();
            return;
        }

        int mode = this.linkConfig.feedbackMode();
        boolean doFlinch = hit.isHeadshot() && mode != LinkedDummyConfig.MODE_DAMAGE_ONLY;
        boolean doHurtFlash = mode == LinkedDummyConfig.MODE_FEEDBACK_ONLY;

        float appliedDamage = 0.0F;
        if (mode != LinkedDummyConfig.MODE_FEEDBACK_ONLY) {
            float scaled = hit.damage() * (this.linkConfig.damageScalePct() / 100.0F);
            if (this.linkConfig.maxDamageCap() > 0.0F) {
                scaled = Math.min(scaled, this.linkConfig.maxDamageCap());
            }
            if (this.linkConfig.nonLethal()) {
                float room = Math.max(0.0F, target.getHealth() - 1.0F);
                scaled = Math.min(scaled, room);
            }
            if (scaled > 0.01F && !target.isCreative() && !target.isSpectator()) {
                target.invulnerableTime = 0;
                target.hurt(target.damageSources().generic(), scaled);
                appliedDamage = scaled;
            } else if (mode == LinkedDummyConfig.MODE_SCALED_AND_FEEDBACK) {
                doHurtFlash = true;
            }
        }

        if (doFlinch || doHurtFlash) {
            BastionNetwork.sendHeadshotFlinch(target, hit.helmetProtected(), hit.hitSideSign(), doFlinch, doHurtFlash);
        }

        if (mode != LinkedDummyConfig.MODE_DAMAGE_ONLY) {
            target.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                    hit.isHeadshot() ? SoundEvents.ANVIL_LAND : SoundEvents.ARMOR_STAND_HIT,
                    SoundSource.PLAYERS,
                    hit.isHeadshot() ? 0.25F : 0.45F,
                    hit.helmetProtected() ? 1.55F : 1.05F);
        }

        String partKey = (hit.hitPartKey() != null && !hit.hitPartKey().isEmpty())
                ? hit.hitPartKey()
                : (hit.isHeadshot() ? "message.tacz_bnb.hit_head" : "message.tacz_bnb.hit_front");
        target.displayClientMessage(
                Component.translatable(
                        "message.tacz_bnb.linked_dummy_feedback",
                        Component.translatable(partKey),
                        String.format("%.1f", appliedDamage)
                ).withStyle(mode == LinkedDummyConfig.MODE_FEEDBACK_ONLY ? ChatFormatting.AQUA : ChatFormatting.GOLD),
                true
        );
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!this.level().isClientSide) {
            TaskLightBlockManager.clearPlayerLight(this.getUUID());
            LinkedDummyTracker.unregister(this);
        }
        super.remove(reason);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.level().isClientSide) {
            return false;
        }
        // 允许创造模式 /kill 等无视无敌的伤害彻底清除假人
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurt(source, amount);
        }

        // Shift + 左键直接拆下并回收假人（关联假人校验配置权，并防止同一 tick 重复销毁刷物）
        if (source.getEntity() instanceof Player player && player.isShiftKeyDown() && !source.isIndirect()) {
            if (this.isRemoved()) {
                return false;
            }
            if (this.linkedMode && player instanceof ServerPlayer sp && !canConfigureBy(sp)) {
                return false;
            }
            packAndDropDummy(player);
            return false;
        }

        // 触发受击动画序号递增，同步给附近客户端播放回弹动画
        this.entityData.set(DATA_LAST_HEADSHOT, pendingHeadshotFlag);
        this.entityData.set(DATA_HIT_SEQ, this.entityData.get(DATA_HIT_SEQ) + 1);
        this.pendingHeadshotFlag = false;

        this.hurtTime = 10;
        this.hurtDuration = 10;
        this.invulnerableTime = 0; // 允许高射速连发枪连续命中测试

        this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.ARMOR_STAND_HIT, SoundSource.NEUTRAL, 0.8f, 1.0f);

        // 爆炸/破片伤害先经过 Bastion 防破片减伤，再叠加原版护甲反馈
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            BlastDamageHandler.BlastResult blast = BlastDamageHandler.applyBlastMitigation(this, source, amount);
            float mitigated = this.getDamageAfterArmorAbsorb(source, blast.finalDamage());
            mitigated = this.getDamageAfterMagicAbsorb(source, mitigated);
            if (source.getEntity() instanceof Player player) {
                int pct = Math.round(blast.mitigationRatio() * 100.0f);
                player.displayClientMessage(
                        Component.translatable(
                                "message.tacz_bnb.dummy_blast_report",
                                String.format("%.1f", amount),
                                String.format("%.1f", mitigated),
                                pct
                        ).withStyle(pct > 0 ? ChatFormatting.AQUA : ChatFormatting.YELLOW),
                        true
                );
            }
            if (this.linkedMode && this.linkConfig.forwardNonGunHits()) {
                scheduleLinkedHitFeedback(mitigated, false, false, 1, "message.tacz_bnb.hit_front");
            }
        } else if (!source.getMsgId().startsWith("tacz")) {
            float mitigated = this.getDamageAfterArmorAbsorb(source, amount);
            mitigated = this.getDamageAfterMagicAbsorb(source, mitigated);
            if (source.getEntity() instanceof Player player) {
                int armorVal = this.getArmorValue();
                Component msg = (mitigated < amount - 0.05f && armorVal > 0)
                        ? Component.translatable(
                                "message.tacz_bnb.dummy_hit_armored",
                                String.format("%.1f", amount),
                                String.format("%.1f", mitigated),
                                armorVal
                        ).withStyle(ChatFormatting.AQUA)
                        : Component.translatable("message.tacz_bnb.dummy_hit_generic", String.format("%.1f", mitigated))
                                .withStyle(ChatFormatting.YELLOW);
                player.displayClientMessage(msg, true);
            }
            if (this.linkedMode && this.linkConfig.forwardNonGunHits()) {
                scheduleLinkedHitFeedback(mitigated, false, false, 1, "message.tacz_bnb.hit_front");
            }
        }

        // 保持满血不死，方便连续测试
        this.setHealth(this.getMaxHealth());
        syncEquippedGearFlags();
        return true;
    }

    @Override
    public InteractionResult interactAt(Player player, Vec3 vec, InteractionHand hand) {
        if (this.level().isClientSide || hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.SUCCESS;
        }

        ItemStack held = player.getItemInHand(hand);

        // 右键拿着头盔/防弹衣/弹挂：直接给假人穿上（如果已有则替换；关联假人校验换装权）
        if (held.getItem() instanceof TacticalHelmetItem) {
            if (this.linkedMode && player instanceof ServerPlayer sp && !canModifyGearBy(sp)) {
                return InteractionResult.CONSUME;
            }
            return equipIntoSlot(player, held, "tactical_helmet");
        }
        if (held.getItem() instanceof PlateCarrierItem) {
            if (this.linkedMode && player instanceof ServerPlayer sp && !canModifyGearBy(sp)) {
                return InteractionResult.CONSUME;
            }
            return equipIntoSlot(player, held, "plate_carrier");
        }
        if (held.getItem() instanceof ChestRigItem) {
            if (this.linkedMode && player instanceof ServerPlayer sp && !canModifyGearBy(sp)) {
                return InteractionResult.CONSUME;
            }
            return equipIntoSlot(player, held, "chest_rig");
        }
        // 手持插板右键测试人偶：根据玩家所站前/后方位直接补充或替换人偶的正面/背面插板
        if (held.getItem() instanceof BallisticPlateItem) {
            if (this.linkedMode && player instanceof ServerPlayer sp && !canModifyGearBy(sp)) {
                return InteractionResult.CONSUME;
            }
            return installPlateOnDummy(player, held);
        }

        // 空手 Shift+右键：链接人偶直接打开配置面板；普通人偶依次卸下装备或回收
        if (held.isEmpty() && player.isShiftKeyDown()) {
            if (this.linkedMode && player instanceof ServerPlayer serverPlayer) {
                if (!canConfigureBy(serverPlayer)) {
                    return InteractionResult.CONSUME;
                }
                BastionNetwork.sendOpenLinkedDummyScreen(
                        serverPlayer,
                        this.getId(),
                        this.linkConfig,
                        ArmorSlotHelper.getEquippedHelmet(this),
                        ArmorSlotHelper.getEquippedCarrier(this),
                        ArmorSlotHelper.getEquippedChestRig(this)
                );
                return InteractionResult.CONSUME;
            }
            if (!removeFirstEquippedGear(player)) {
                packAndDropDummy(player);
            }
            return InteractionResult.CONSUME;
        }

        // 普通空手右键：让假人转身面向玩家，方便测试正面/背面插板
        if (held.isEmpty()) {
            float yaw = player.getYRot() + 180.0f;
            this.setYRot(yaw);
            this.setYBodyRot(yaw);
            this.setYHeadRot(yaw);
            this.yRotO = yaw;
            this.yBodyRotO = yaw;
            this.yHeadRotO = yaw;
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                    SoundEvents.ARMOR_STAND_PLACE, SoundSource.NEUTRAL, 0.6f, 1.2f);
            return InteractionResult.CONSUME;
        }

        return InteractionResult.PASS;
    }

    private final NonNullList<ItemStack> fallbackArmor = NonNullList.withSize(4, ItemStack.EMPTY);

    private InteractionResult installPlateOnDummy(Player player, ItemStack heldPlate) {
        ItemStack carrier = ArmorSlotHelper.getEquippedCarrier(this);
        if (carrier.isEmpty() || !(carrier.getItem() instanceof PlateCarrierItem pc) || !pc.supportsPlates()) {
            player.displayClientMessage(
                    Component.translatable("message.tacz_bnb.dummy_needs_carrier").withStyle(ChatFormatting.YELLOW),
                    true
            );
            return InteractionResult.CONSUME;
        }

        Vec3 dummyForward = Vec3.directionFromRotation(0.0f, this.yBodyRot);
        Vec3 toPlayer = player.position().subtract(this.position());
        boolean isFront = dummyForward.x * toPlayer.x + dummyForward.z * toPlayer.z >= 0.0;
        int targetSlot = isFront ? PlateCarrierStorage.SLOT_FRONT : PlateCarrierStorage.SLOT_BACK;

        ItemStack updatedCarrier = carrier.copy();
        ItemStack previous = PlateCarrierStorage.getPlate(updatedCarrier, targetSlot).copy();
        ItemStack toInstall = heldPlate.copyWithCount(1);
        PlateCarrierStorage.setPlate(updatedCarrier, targetSlot, toInstall);
        ArmorSlotHelper.saveEquippedCarrier(this, updatedCarrier);

        if (!player.isCreative()) {
            heldPlate.shrink(1);
        }
        if (!previous.isEmpty() && !player.getInventory().add(previous)) {
            player.drop(previous, false);
        }
        syncEquippedGearFlags();
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                ModSounds.PLATE_PAT_LOCK.get(), SoundSource.NEUTRAL, 0.78f, 1.02f);
        player.displayClientMessage(
                Component.translatable(
                        "message.tacz_bnb.plate_inserted",
                        toInstall.getHoverName(),
                        Component.translatable(isFront ? "gui.tacz_bnb.front_plate" : "gui.tacz_bnb.back_plate")
                ).withStyle(ChatFormatting.GREEN),
                true
        );
        return InteractionResult.CONSUME;
    }

    private InteractionResult equipIntoSlot(Player player, ItemStack held, String slotId) {
        if (this.linkedMode && this.linkConfig.hasTarget() && this.getServer() != null) {
            java.util.UUID targetUuid = this.linkConfig.targetUuid();
            ServerPlayer target = this.getServer().getPlayerList().getPlayer(targetUuid);
            if (target != null && !LinkedDummyTracker.getGearInSlot(target, slotId).isEmpty()) {
                player.displayClientMessage(
                        Component.translatable(
                                "message.tacz_bnb.linked_dummy.dummy_slot_blocked",
                                target.getGameProfile().getName()
                        ).withStyle(ChatFormatting.RED),
                        true
                );
                return InteractionResult.CONSUME;
            }
            if (LinkedDummyTracker.findBoundDummyWithSlot(targetUuid, slotId, this.getUUID()) != null) {
                player.displayClientMessage(
                        Component.translatable(
                                "message.tacz_bnb.linked_dummy.other_dummy_blocked",
                                this.linkConfig.targetName()
                        ).withStyle(ChatFormatting.RED),
                        true
                );
                return InteractionResult.CONSUME;
            }
        }

        ItemStack toEquip = held.copyWithCount(1);
        ItemStack previous = ItemStack.EMPTY;
        boolean equipped = false;

        if (CuriosCompat.isLoaded()) {
            previous = CuriosCompat.getCurioStack(this, slotId, st -> true).copy();
            equipped = CuriosCompat.setCurioStack(this, slotId, toEquip);
        }
        if (!equipped) {
            EquipmentSlot vanillaSlot = ArmorSlotHelper.SLOT_HELMET.equals(slotId) ? EquipmentSlot.HEAD : EquipmentSlot.CHEST;
            previous = getItemBySlot(vanillaSlot).copy();
            setItemSlot(vanillaSlot, toEquip);
            equipped = true;
        }

        if (equipped) {
            if (!player.isCreative()) {
                held.shrink(1);
            }
            if (!previous.isEmpty() && !player.getInventory().add(previous)) {
                player.drop(previous, false);
            }
            syncEquippedGearFlags();
            if (this.linkedMode) {
                LinkedDummyTracker.syncBlockedMaskByUuid(this.getServer(), this.linkConfig.targetUuid());
            }
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                    ModSounds.REFIT_EQUIP.get(), SoundSource.NEUTRAL, 0.74f, 1.00f);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    private boolean removeFirstEquippedGear(Player player) {
        boolean removedAny = false;
        if (CuriosCompat.isLoaded()) {
            for (String slotId : GEAR_SLOTS) {
                ItemStack existing = CuriosCompat.getCurioStack(this, slotId, st -> true);
                if (!existing.isEmpty()) {
                    ItemStack copy = existing.copy();
                    CuriosCompat.setCurioStack(this, slotId, ItemStack.EMPTY);
                    if (!player.getInventory().add(copy)) {
                        player.drop(copy, false);
                    }
                    removedAny = true;
                    break;
                }
            }
        }
        if (!removedAny) {
            for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST}) {
                ItemStack existing = getItemBySlot(slot);
                if (!existing.isEmpty()) {
                    ItemStack copy = existing.copy();
                    setItemSlot(slot, ItemStack.EMPTY);
                    if (!player.getInventory().add(copy)) {
                        player.drop(copy, false);
                    }
                    removedAny = true;
                    break;
                }
            }
        }
        if (removedAny) {
            syncEquippedGearFlags();
            if (this.linkedMode) {
                LinkedDummyTracker.syncBlockedMaskByUuid(this.getServer(), this.linkConfig.targetUuid());
            }
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                    ModSounds.REFIT_REMOVE.get(), SoundSource.NEUTRAL, 0.72f, 1.02f);
        }
        return removedAny;
    }

    /**
     * 面板内点击装备槽位或“全部卸下”：
     * slotIndex: 0=头盔, 1=防弹衣, 2=弹挂, -1=全部卸下。
     */
    public void handlePanelGearAction(ServerPlayer player, int slotIndex) {
        if (slotIndex < 0) {
            boolean any = false;
            while (removeFirstEquippedGear(player)) {
                any = true;
            }
            if (any) {
                LinkedDummyTracker.syncBlockedMaskByUuid(this.getServer(), this.linkConfig.targetUuid());
            }
        } else if (slotIndex < GEAR_SLOTS.length) {
            String slotId = GEAR_SLOTS[slotIndex];
            ItemStack existing = LinkedDummyTracker.getGearInSlot(this, slotId);
            if (!existing.isEmpty()) {
                ItemStack copy = existing.copy();
                boolean cleared = false;
                if (CuriosCompat.isLoaded() && !CuriosCompat.getCurioStack(this, slotId, st -> true).isEmpty()) {
                    cleared = CuriosCompat.setCurioStack(this, slotId, ItemStack.EMPTY);
                }
                if (!cleared) {
                    EquipmentSlot vanillaSlot = ArmorSlotHelper.SLOT_HELMET.equals(slotId)
                            ? EquipmentSlot.HEAD : EquipmentSlot.CHEST;
                    setItemSlot(vanillaSlot, ItemStack.EMPTY);
                }
                if (!player.getInventory().add(copy)) {
                    player.drop(copy, false);
                }
                syncEquippedGearFlags();
                LinkedDummyTracker.syncBlockedMaskByUuid(this.getServer(), this.linkConfig.targetUuid());
                this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                        ModSounds.REFIT_REMOVE.get(), SoundSource.NEUTRAL, 0.72f, 1.02f);
            } else {
                ItemStack mainHeld = player.getMainHandItem();
                boolean matches = (slotIndex == 0 && mainHeld.getItem() instanceof TacticalHelmetItem)
                        || (slotIndex == 1 && mainHeld.getItem() instanceof PlateCarrierItem)
                        || (slotIndex == 2 && mainHeld.getItem() instanceof ChestRigItem);
                if (matches) {
                    equipIntoSlot(player, mainHeld, slotId);
                }
            }
        }
        BastionNetwork.sendDummyGearUpdate(
                player,
                this.getId(),
                ArmorSlotHelper.getEquippedHelmet(this),
                ArmorSlotHelper.getEquippedCarrier(this),
                ArmorSlotHelper.getEquippedChestRig(this)
        );
    }

    private void packAndDropDummy(Player player) {
        if (CuriosCompat.isLoaded()) {
            for (String slotId : GEAR_SLOTS) {
                ItemStack existing = CuriosCompat.getCurioStack(this, slotId, st -> true);
                if (!existing.isEmpty()) {
                    this.spawnAtLocation(existing.copy());
                    CuriosCompat.setCurioStack(this, slotId, ItemStack.EMPTY);
                }
            }
        }
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST}) {
            ItemStack existing = getItemBySlot(slot);
            if (!existing.isEmpty()) {
                this.spawnAtLocation(existing.copy());
                setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        ItemStack dummyItem = new ItemStack(
                this.linkedMode ? ModItems.LINKED_BALLISTIC_DUMMY.get() : ModItems.BALLISTIC_DUMMY.get()
        );
        if (this.linkedMode) {
            LinkedDummyConfig savedCfg = this.linkConfig;
            if (savedCfg.hasTarget() && !player.getUUID().equals(savedCfg.targetUuid())
                    && !LinkedDummyConfig.canBindOthers(player)) {
                savedCfg = savedCfg.withoutTarget();
            }
            dummyItem.getOrCreateTag().put(LinkedDummyConfig.TAG_LINK_CONFIG, savedCfg.toNbt());
        }
        if (!player.isCreative() || !player.getInventory().contains(dummyItem)) {
            if (!player.getInventory().add(dummyItem)) {
                this.spawnAtLocation(dummyItem);
            }
        }
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.ARMOR_STAND_BREAK, SoundSource.NEUTRAL, 0.8f, 1.0f);
        this.discard();
    }

    /**
     * 同步假人当前穿戴状态到客户端，用于渲染头盔/防弹衣/弹挂外观
     */
    public void syncEquippedGearFlags() {
        if (this.level().isClientSide) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(this);
        ItemStack carrier = ArmorSlotHelper.getEquippedCarrier(this);
        ItemStack rig = ArmorSlotHelper.getEquippedChestRig(this);

        this.entityData.set(DATA_HAS_HELMET, !helmet.isEmpty());
        ItemStack nextHelmet = helmet.isEmpty() ? ItemStack.EMPTY : helmet.copy();
        if (!ItemStack.matches(this.entityData.get(DATA_HELMET_STACK), nextHelmet)) {
            this.entityData.set(DATA_HELMET_STACK, nextHelmet);
        }
        this.entityData.set(DATA_HAS_RIG, !rig.isEmpty());
        if (carrier.getItem() instanceof PlateCarrierItem pc) {
            this.entityData.set(DATA_CARRIER_MODEL_KEY, pc.getModelKey());
            ItemStack patchStack = PlateCarrierStorage.getFlagPatch(carrier);
            this.entityData.set(DATA_FLAG_PATCH_KEY,
                    patchStack.getItem() instanceof com.taczbastion.item.FlagPatchItem fp ? fp.getFlagKey() : "");
            this.entityData.set(DATA_LEFT_SHOULDER_KEY,
                    getItemPath(PlateCarrierStorage.getModule(carrier, PlateCarrierStorage.MODULE_SHOULDER_LEFT)));
            this.entityData.set(DATA_RIGHT_SHOULDER_KEY,
                    getItemPath(PlateCarrierStorage.getModule(carrier, PlateCarrierStorage.MODULE_SHOULDER_RIGHT)));
            this.entityData.set(DATA_GROIN_KEY,
                    getItemPath(PlateCarrierStorage.getModule(carrier, PlateCarrierStorage.MODULE_GROIN)));
        } else {
            this.entityData.set(DATA_CARRIER_MODEL_KEY, "");
            this.entityData.set(DATA_FLAG_PATCH_KEY, "");
            this.entityData.set(DATA_LEFT_SHOULDER_KEY, "");
            this.entityData.set(DATA_RIGHT_SHOULDER_KEY, "");
            this.entityData.set(DATA_GROIN_KEY, "");
        }

        int visualState = 0;
        if (!carrier.isEmpty()) {
            int frontScars = PlateCarrierStorage.getCarrierSideScarsMask(carrier, PlateCarrierStorage.SLOT_FRONT) & 0x1FF;
            int backScars = PlateCarrierStorage.getCarrierSideScarsMask(carrier, PlateCarrierStorage.SLOT_BACK) & 0x1FF;
            visualState |= frontScars;
            visualState |= (backScars << 9);
            if (PlateCarrierStorage.hasPlate(carrier, PlateCarrierStorage.SLOT_FRONT)) {
                visualState |= (1 << 24);
            }
            if (PlateCarrierStorage.hasPlate(carrier, PlateCarrierStorage.SLOT_BACK)) {
                visualState |= (1 << 25);
            }
        }
        if (!helmet.isEmpty()) {
            int helmetScars = PlateCarrierStorage.getHelmetScarsMask(helmet) & 0x3F;
            visualState |= (helmetScars << 18);
        }
        this.entityData.set(DATA_VISUAL_STATE, visualState);

        int pouchState = 0;
        if (!carrier.isEmpty()) {
            pouchState |= (PlateCarrierStorage.getCarrierPouchFillMask(carrier) & 0xFF);
            if (PlateCarrierStorage.hasLeftShoulderModule(carrier)) {
                pouchState |= (1 << 8);
            }
            if (PlateCarrierStorage.hasGroinModule(carrier)) {
                pouchState |= (1 << 9);
            }
            if (PlateCarrierStorage.hasRightShoulderModule(carrier)) {
                pouchState |= (1 << 10);
            }
        }
        if (!rig.isEmpty()) {
            pouchState |= ((PlateCarrierStorage.getRigPouchFillMask(rig) & 0xFFFF) << 11);
        }
        this.entityData.set(DATA_POUCH_STATE, pouchState);

        CompoundTag decalTag = new CompoundTag();
        if (!carrier.isEmpty()) {
            int[] cd = PlateCarrierStorage.getCarrierCombinedDecals(carrier);
            if (cd.length > 0) {
                decalTag.putIntArray("c", cd);
            }
        }
        if (!helmet.isEmpty()) {
            int[] hd = PlateCarrierStorage.getHitDecals(helmet);
            if (hd.length > 0) {
                decalTag.putIntArray("h", hd);
            }
        }
        this.entityData.set(DATA_HIT_DECALS, decalTag);
    }

    public boolean hasEquippedHelmet() {
        return this.entityData.get(DATA_HAS_HELMET);
    }

    public ItemStack getVisualHelmetStack() {
        return this.entityData.get(DATA_HELMET_STACK);
    }

    public String getEquippedCarrierModelKey() {
        return this.entityData.get(DATA_CARRIER_MODEL_KEY);
    }

    public String getVisualFlagPatchKey() {
        return this.entityData.get(DATA_FLAG_PATCH_KEY);
    }

    public String getVisualLeftShoulderKey() {
        return this.entityData.get(DATA_LEFT_SHOULDER_KEY);
    }

    public String getVisualRightShoulderKey() {
        return this.entityData.get(DATA_RIGHT_SHOULDER_KEY);
    }

    public String getVisualGroinKey() {
        return this.entityData.get(DATA_GROIN_KEY);
    }

    private static String getItemPath(ItemStack stack) {
        if (stack.isEmpty()) {
            return "";
        }
        net.minecraft.resources.ResourceLocation key =
                net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        return key != null ? key.getPath() : "";
    }

    public boolean hasEquippedRig() {
        return this.entityData.get(DATA_HAS_RIG);
    }

    public int getVisualFrontScars() {
        return this.entityData.get(DATA_VISUAL_STATE) & 0x1FF;
    }

    public int getVisualBackScars() {
        return (this.entityData.get(DATA_VISUAL_STATE) >>> 9) & 0x1FF;
    }

    public int getVisualHelmetScars() {
        return (this.entityData.get(DATA_VISUAL_STATE) >>> 18) & 0x3F;
    }

    public boolean hasVisualFrontPlate() {
        return (this.entityData.get(DATA_VISUAL_STATE) & (1 << 24)) != 0;
    }

    public boolean hasVisualBackPlate() {
        return (this.entityData.get(DATA_VISUAL_STATE) & (1 << 25)) != 0;
    }

    public int getVisualCarrierPouchMask() {
        return this.entityData.get(DATA_POUCH_STATE) & 0xFF;
    }

    public int getVisualRigPouchMask() {
        return (this.entityData.get(DATA_POUCH_STATE) >>> 11) & 0xFFFF;
    }

    public boolean hasVisualLeftShoulderModule() {
        return (this.entityData.get(DATA_POUCH_STATE) & (1 << 8)) != 0;
    }

    public boolean hasVisualRightShoulderModule() {
        return (this.entityData.get(DATA_POUCH_STATE) & (1 << 10)) != 0;
    }

    public boolean hasVisualGroinModule() {
        return (this.entityData.get(DATA_POUCH_STATE) & (1 << 9)) != 0;
    }

    public int[] getVisualCarrierDecals() {
        CompoundTag tag = this.entityData.get(DATA_HIT_DECALS);
        return tag.contains("c", net.minecraft.nbt.Tag.TAG_INT_ARRAY) ? tag.getIntArray("c") : new int[0];
    }

    public int[] getVisualHelmetDecals() {
        CompoundTag tag = this.entityData.get(DATA_HIT_DECALS);
        return tag.contains("h", net.minecraft.nbt.Tag.TAG_INT_ARRAY) ? tag.getIntArray("h") : new int[0];
    }

    @Override
    public void knockback(double strength, double x, double z) {
        // 靶子固定在底座上，不产生击退位移
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(net.minecraft.world.entity.Entity entity) {
        // 不被玩家或生物推走
    }

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return fallbackArmor;
    }

    @Override
    public Iterable<ItemStack> getHandSlots() {
        return Collections.emptyList();
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return slot.getType() == EquipmentSlot.Type.ARMOR ? fallbackArmor.get(slot.getIndex()) : ItemStack.EMPTY;
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
        if (slot.getType() == EquipmentSlot.Type.ARMOR) {
            fallbackArmor.set(slot.getIndex(), stack);
        }
    }

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (this.ownerUuid != null) {
            tag.putUUID("OwnerUuid", this.ownerUuid);
        }
        ListTag fallbackList = new ListTag();
        for (ItemStack armorStack : this.fallbackArmor) {
            CompoundTag itemTag = new CompoundTag();
            if (!armorStack.isEmpty()) {
                armorStack.save(itemTag);
            }
            fallbackList.add(itemTag);
        }
        tag.put("FallbackArmor", fallbackList);
        tag.putBoolean("LinkedMode", this.linkedMode);
        if (this.linkedMode) {
            tag.put(LinkedDummyConfig.TAG_LINK_CONFIG, this.linkConfig.toNbt());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.ownerUuid = tag.hasUUID("OwnerUuid") ? tag.getUUID("OwnerUuid") : null;
        for (int i = 0; i < this.fallbackArmor.size(); i++) {
            this.fallbackArmor.set(i, ItemStack.EMPTY);
        }
        if (tag.contains("FallbackArmor", Tag.TAG_LIST)) {
            ListTag fallbackList = tag.getList("FallbackArmor", Tag.TAG_COMPOUND);
            int limit = Math.min(this.fallbackArmor.size(), fallbackList.size());
            for (int i = 0; i < limit; i++) {
                CompoundTag itemTag = fallbackList.getCompound(i);
                this.fallbackArmor.set(i, itemTag.isEmpty() ? ItemStack.EMPTY : ItemStack.of(itemTag));
            }
        }
        boolean linked = tag.getBoolean("LinkedMode");
        LinkedDummyConfig cfg = linked && tag.contains(LinkedDummyConfig.TAG_LINK_CONFIG)
                ? LinkedDummyConfig.fromNbt(tag.getCompound(LinkedDummyConfig.TAG_LINK_CONFIG))
                : LinkedDummyConfig.defaults();
        setLinkedConfig(linked, cfg);
    }
}
