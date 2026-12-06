package com.taczbastion.combat;

import com.taczbastion.BastionConfig;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.armor.TaskLightBlockManager;
import com.taczbastion.entity.BallisticDummyEntity;
import com.taczbastion.entity.LinkedDummyTracker;
import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.registry.ModSounds;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * “Blast（爆破与防破片）”机制处理器：
 * 针对原版爆炸、手雷、RPG/榴弹等 IS_EXPLOSION 伤害，按防弹衣防破片抗性、护肩/护裆覆盖率、
 * 朝向侧硬插板缓冲以及战术头盔进行分级减伤，并对朝向侧内衬/插板/头盔产生合理磨损。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BlastDamageHandler {
    private static final float MAX_BLAST_MITIGATION = 0.75f;
    private static final float HELMET_BLAST_BONUS = 0.10f;
    private static final float PLATE_BLAST_BONUS = 0.10f;
    /** 线程局部重入守卫：防止 applyGrenadeBlast 调用 victim.hurt(explosion) 时在 onLivingHurt 或 BallisticDummyEntity 中二次减伤/磨损。 */
    private record PendingBlast(int entityId, BlastResult result) {
    }

    private static final ThreadLocal<PendingBlast> PRECOMPUTED_GRENADE_BLAST = new ThreadLocal<>();

    public record BlastResult(float finalDamage, float mitigationRatio) {
    }

    private BlastDamageHandler() {
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (!event.getSource().is(DamageTypeTags.IS_EXPLOSION)) {
            return;
        }
        PendingBlast pending = PRECOMPUTED_GRENADE_BLAST.get();
        if (pending != null && pending.entityId() == event.getEntity().getId()) {
            event.setAmount(pending.result().finalDamage());
            return;
        }
        float raw = event.getAmount();
        if (raw <= 0.0f) {
            return;
        }
        BlastResult result = applyBlastMitigation(event.getEntity(), event.getSource(), raw);
        if (result.mitigationRatio() > 0.0f) {
            event.setAmount(result.finalDamage());
        }
    }

    /**
     * 战术手雷单次聚合结算入口：
     * 将单次起爆命中的超压冲击波与多枚破片合并结算，避免多段 hurt 被原版无敌帧吞伤；
     * - 破片受凯夫拉/芳纶软甲、护肩/护裆、插板与头盔/护目镜/面罩高额格挡；
     * - 温压弹（thermobaric = true）超压冲击波大幅绕过护甲减伤并加重软甲内衬灼烧磨损。
     */
    public static void applyGrenadeBlast(
            LivingEntity victim,
            Vec3 blastCenter,
            @Nullable Entity owner,
            @Nullable Entity directEntity,
            float overpressureDmg,
            int shrapnelHits,
            float shrapnelDmgPerHit,
            boolean thermobaric
    ) {
        applyGrenadeBlast(victim, blastCenter, owner, directEntity, overpressureDmg, shrapnelHits, shrapnelDmgPerHit, thermobaric, 1.0f);
    }

    public static void applyGrenadeBlast(
            LivingEntity victim,
            Vec3 blastCenter,
            @Nullable Entity owner,
            @Nullable Entity directEntity,
            float overpressureDmg,
            int shrapnelHits,
            float shrapnelDmgPerHit,
            boolean thermobaric,
            float shockwaveMult
    ) {
        if (victim == null || victim.level().isClientSide || !victim.isAlive()) {
            return;
        }
        if (victim instanceof Player player && player.isSpectator()) {
            return;
        }
        boolean isCreativePlayer = victim instanceof Player player && player.isCreative();
        float rawOverpressure = Math.max(0.0f, overpressureDmg);
        float rawShrapnel = Math.max(0, shrapnelHits) * Math.max(0.0f, shrapnelDmgPerHit);
        float rawTotal = rawOverpressure + rawShrapnel;
        if (rawTotal <= 0.001f) {
            return;
        }

        if (!isCreativePlayer) {
            DamageSource source = victim.level().damageSources().explosion(directEntity, owner);
            if (victim.isInvulnerableTo(source)) {
                return;
            }

            boolean frontBlast = isFrontBlastFromPos(blastCenter, victim);
            float wearScale = BastionConfig.getExplosiveArmorWearScale();
            float wearReference = wearScale > 0.001f
                    ? (thermobaric ? rawTotal * 1.35f : rawTotal) * 0.55f * wearScale
                    : 0.0f;
            float armorProtection = evaluateArmorProtectionAndWear(victim, frontBlast, wearReference);

            float shrapnelMit = Math.min(0.85f, armorProtection * 1.10f);
            float overpressureMit = thermobaric ? (armorProtection * 0.28f) : (armorProtection * 0.60f);

            float finalOverpressure = rawOverpressure * (1.0f - overpressureMit);
            float finalShrapnel = rawShrapnel * (1.0f - shrapnelMit);
            float finalDamage = Math.min(rawTotal, Math.max(0.5f, finalOverpressure + finalShrapnel));
            float effectiveMitigation = Mth.clamp(1.0f - (finalDamage / rawTotal), 0.0f, 0.95f);

            if (effectiveMitigation > 0.0f) {
                victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                        ModSounds.ARMOR_IMPACT_SOFT.get(), SoundSource.PLAYERS, 0.56f,
                        0.82f + victim.getRandom().nextFloat() * 0.12f);
            }

            BlastResult precomputed = new BlastResult(finalDamage, effectiveMitigation);
            PendingBlast prevPending = PRECOMPUTED_GRENADE_BLAST.get();
            PRECOMPUTED_GRENADE_BLAST.set(new PendingBlast(victim.getId(), precomputed));
            try {
                victim.hurt(source, rawTotal);
            } finally {
                if (prevPending != null) {
                    PRECOMPUTED_GRENADE_BLAST.set(prevPending);
                } else {
                    PRECOMPUTED_GRENADE_BLAST.remove();
                }
            }
        }

        // 超压冲击波三维掀飞冲量 + 近中距气浪打断疾跑/踉跄失衡（地面创造模式可体验免伤抛飞；飞行创造、旁观与测试靶子除外；击杀瞬间仍保留抛飞动能）
        float knockbackScale = BastionConfig.getExplosiveKnockbackScale();
        if (knockbackScale > 0.001f && !(victim instanceof BallisticDummyEntity) && rawOverpressure > 0.35f) {
            boolean creativeFlying = isCreativePlayer && ((Player) victim).getAbilities().flying;
            if (!creativeFlying) {
                double safeMult = Math.max(0.25f, shockwaveMult);
                double push = Mth.clamp((rawOverpressure / (thermobaric ? 10.5 : 14.5)) * safeMult, 0.42, thermobaric ? 2.25 : 1.65) * knockbackScale;
                pushLivingFromBlast(victim, blastCenter, push, thermobaric);
            }

            if (!isCreativePlayer && victim.isAlive() && rawOverpressure >= 1.5f) {
                if (victim instanceof Player p) {
                    p.setSprinting(false);
                }
                int slowTicks = Mth.clamp(Math.round((14.0f + rawOverpressure * 2.2f) * Math.min(knockbackScale, 1.8f)), 16, 46);
                int amp = (rawOverpressure >= 6.0f || thermobaric) ? 1 : 0;
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, slowTicks, amp, false, false, true));
            }
        }
    }

    /**
     * 对处于杀伤圈外、冲击波影响带内（radius < dist <= scanRadius）的活体生物施加轻度气浪推力与打断疾跑失衡。
     */
    public static void applyOuterShockwavePush(LivingEntity victim, Vec3 blastCenter, float intensity, boolean thermobaric) {
        if (victim == null || blastCenter == null || victim.level().isClientSide || !victim.isAlive()) {
            return;
        }
        if (victim instanceof BallisticDummyEntity) {
            return;
        }
        if (victim instanceof Player p && p.isSpectator()) {
            return;
        }
        boolean isCreativePlayer = victim instanceof Player p && p.isCreative();
        if (isCreativePlayer && ((Player) victim).getAbilities().flying) {
            return;
        }
        float knockbackScale = BastionConfig.getExplosiveKnockbackScale();
        if (knockbackScale <= 0.001f || intensity <= 0.05f) {
            return;
        }
        double push = Mth.clamp(0.28 + intensity * (thermobaric ? 0.62 : 0.46), 0.28, thermobaric ? 0.92 : 0.72) * knockbackScale;
        pushLivingFromBlast(victim, blastCenter, push, thermobaric);
        if (!isCreativePlayer) {
            if (victim instanceof Player p) {
                p.setSprinting(false);
            }
            if (intensity > 0.35f) {
                int slowTicks = Mth.clamp(Math.round(12.0f + intensity * 10.0f), 14, 22);
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, slowTicks, 0, false, false, true));
            }
        }
    }

    private static void pushLivingFromBlast(LivingEntity victim, Vec3 blastCenter, double push, boolean thermobaric) {
        Vec3 away = victim.getBoundingBox().getCenter().subtract(blastCenter);
        Vec3 horiz = new Vec3(away.x, 0.0, away.z);
        Vec3 dir = horiz.lengthSqr() > 1.0E-4 ? horiz.normalize() : Vec3.ZERO;
        double kbScale = Math.max(1.0, BastionConfig.getExplosiveKnockbackScale());
        double vy;
        if (blastCenter.y <= victim.getEyeY() + 0.8) {
            double maxVy = Math.min(1.38, (thermobaric ? 1.18 : 0.98) * kbScale);
            vy = Mth.clamp(0.32 + push * 0.44, 0.32, maxVy);
        } else {
            vy = Mth.clamp(0.24 + push * 0.26, 0.24, 0.65);
        }
        if (victim instanceof Player p && p.getAbilities().flying) {
            push *= 0.25;
            vy *= 0.25;
        }
        Vec3 cur = victim.getDeltaMovement();
        double nextY = Math.max(cur.y * 0.35 + vy, vy);
        victim.setOnGround(false);
        victim.setDeltaMovement(cur.x * 0.4 + dir.x * push, Math.min(1.42, nextY), cur.z * 0.4 + dir.z * push);
        victim.hasImpulse = true;
        victim.hurtMarked = true;
        if (victim instanceof ServerPlayer sp) {
            sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
        }
    }

    public static BlastResult applyBlastMitigation(LivingEntity victim, DamageSource source, float rawAmount) {
        if (victim == null || rawAmount <= 0.0f) {
            return new BlastResult(rawAmount, 0.0f);
        }
        PendingBlast pending = PRECOMPUTED_GRENADE_BLAST.get();
        if (pending != null && pending.entityId() == victim.getId()) {
            return pending.result();
        }

        boolean frontBlast = isFrontBlast(source, victim);
        float totalMitigation = evaluateArmorProtectionAndWear(victim, frontBlast, rawAmount);
        if (totalMitigation <= 0.0f) {
            return new BlastResult(rawAmount, 0.0f);
        }

        float finalDamage = Math.min(rawAmount, Math.max(0.5f, rawAmount * (1.0f - totalMitigation)));
        victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                ModSounds.ARMOR_IMPACT_SOFT.get(), SoundSource.PLAYERS, 0.56f,
                0.82f + victim.getRandom().nextFloat() * 0.12f);
        return new BlastResult(finalDamage, totalMitigation);
    }

    private static float evaluateArmorProtectionAndWear(LivingEntity victim, boolean frontBlast, float wearBasis) {
        float totalMitigation = 0.0f;

        LivingEntity carrierOwner = LinkedDummyTracker.resolveEffectiveCarrierOwner(victim);
        ItemStack carrierStack = ArmorSlotHelper.getEquippedCarrier(carrierOwner);
        if (carrierStack.getItem() instanceof PlateCarrierItem carrier) {
            boolean carrierDirty = false;

            float vestFrag = carrier.getEffectiveBlastMitigation(carrierStack);
            if (vestFrag > 0.0f && !PlateCarrierStorage.isSideSoftBroken(carrierStack, frontBlast)) {
                totalMitigation += vestFrag;
                if (wearBasis > 0.001f && carrierStack.isDamageableItem() && carrierStack.getMaxDamage() > 0) {
                    int softWear = Math.max(1, Math.round(wearBasis * 0.35f));
                    int prevWear = PlateCarrierStorage.getSideSoftWear(carrierStack, frontBlast);
                    int nextWear = PlateCarrierStorage.damageSideSoft(carrierStack, frontBlast, softWear);
                    if (prevWear < carrierStack.getMaxDamage() && nextWear >= carrierStack.getMaxDamage()) {
                        victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                                ModSounds.ARMOR_SHATTER.get(), SoundSource.PLAYERS, 0.88f, 0.88f);
                    }
                    carrierDirty = true;
                }
            }

            if (carrier.supportsPlates()) {
                int plateSlot = frontBlast ? PlateCarrierStorage.SLOT_FRONT : PlateCarrierStorage.SLOT_BACK;
                ItemStack plateStack = PlateCarrierStorage.getPlate(carrierStack, plateSlot);
                if (!plateStack.isEmpty() && plateStack.getItem() instanceof BallisticPlateItem && !isBroken(plateStack)) {
                    totalMitigation += PLATE_BLAST_BONUS;
                    if (wearBasis > 0.001f && plateStack.isDamageableItem() && plateStack.getMaxDamage() > 0) {
                        int plateWear = Math.max(1, Math.round(wearBasis * 0.15f));
                        int plateMax = plateStack.getMaxDamage();
                        int nextDamage = (int) Math.min((long) plateMax, (long) plateStack.getDamageValue() + plateWear);
                        plateStack.setDamageValue(nextDamage);
                        PlateCarrierStorage.setPlate(carrierStack, plateSlot, plateStack);
                        if (nextDamage >= plateMax) {
                            victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                                    ModSounds.ARMOR_SHATTER.get(), SoundSource.PLAYERS, 0.88f, 0.98f);
                        }
                        carrierDirty = true;
                    }
                }
            }

            if (carrierDirty) {
                ArmorSlotHelper.saveEquippedCarrier(carrierOwner, carrierStack);
                if (carrierOwner instanceof BallisticDummyEntity linkedDummy) {
                    linkedDummy.syncEquippedGearFlags();
                }
            }
        }

        LivingEntity helmetOwner = LinkedDummyTracker.resolveEffectiveHelmetOwner(victim);
        ItemStack helmetStack = ArmorSlotHelper.getEquippedHelmet(helmetOwner);
        if (helmetStack.getItem() instanceof TacticalHelmetItem helmetItem && !isBroken(helmetStack)) {
            totalMitigation += helmetItem.getBlastMitigation();
            if (HelmetStorage.isGogglesDown(helmetStack)) {
                totalMitigation += 0.12f;
            }
            if (helmetItem.supportsVisor()
                    && (helmetItem.hasBuiltInVisor() || HelmetStorage.hasVisor(helmetStack))
                    && (!HelmetStorage.hasVisor(helmetStack) || HelmetStorage.isVisorDown(helmetStack))) {
                HelmetModuleSpec visorSpec = HelmetModuleSpec.of(
                        HelmetStorage.getModule(helmetStack, HelmetStorage.SLOT_VISOR));
                totalMitigation += (visorSpec != null ? visorSpec.visorBlastBonus() : HELMET_BLAST_BONUS);
            }
            if (wearBasis > 0.001f && helmetStack.isDamageableItem() && helmetStack.getMaxDamage() > 0) {
                int helmetWear = Math.max(1, Math.round(wearBasis * 0.25f));
                int helmetMax = helmetStack.getMaxDamage();
                int nextDamage = (int) Math.min((long) helmetMax, (long) helmetStack.getDamageValue() + helmetWear);
                helmetStack.setDamageValue(nextDamage);
                if (nextDamage >= helmetMax) {
                    if (!HelmetStorage.areElectronicsUsable(helmetStack)) {
                        TaskLightBlockManager.clearPlayerLight(helmetOwner.getUUID());
                    }
                    victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                            ModSounds.ARMOR_SHATTER.get(), SoundSource.PLAYERS, 0.88f, 0.98f);
                }
                ArmorSlotHelper.saveEquippedHelmet(helmetOwner, helmetStack);
                if (helmetOwner instanceof BallisticDummyEntity linkedDummy) {
                    linkedDummy.syncEquippedGearFlags();
                }
            }
        }

        return Math.min(MAX_BLAST_MITIGATION, totalMitigation);
    }

    /**
     * 统一腐蚀受损护具耐久（供强酸气雾/酸池与高温燃蚀共用）：按配置倍率磨损防弹衣前后软甲、插板与战术头盔。
     */
    public static void corrodeEquippedArmor(
            LivingEntity victim,
            int carrierSoftWear,
            int plateWear,
            int helmetWear,
            float wearScale
    ) {
        if (victim == null || victim.level().isClientSide || wearScale <= 0.001F) {
            return;
        }
        int scaledSoft = carrierSoftWear > 0 ? Math.max(1, Math.round(carrierSoftWear * wearScale)) : 0;
        int scaledPlate = plateWear > 0 ? Math.max(1, Math.round(plateWear * wearScale)) : 0;
        int scaledHelmet = helmetWear > 0 ? Math.max(1, Math.round(helmetWear * wearScale)) : 0;

        if (scaledSoft > 0 || scaledPlate > 0) {
            LivingEntity carrierOwner = LinkedDummyTracker.resolveEffectiveCarrierOwner(victim);
            ItemStack carrierStack = ArmorSlotHelper.getEquippedCarrier(carrierOwner);
            if (carrierStack.getItem() instanceof PlateCarrierItem carrier) {
                boolean dirty = false;
                boolean shattered = false;
                if (scaledSoft > 0 && carrierStack.isDamageableItem() && carrierStack.getMaxDamage() > 0) {
                    int prevFront = PlateCarrierStorage.getSideSoftWear(carrierStack, true);
                    int nextFront = PlateCarrierStorage.damageSideSoft(carrierStack, true, scaledSoft);
                    int prevBack = PlateCarrierStorage.getSideSoftWear(carrierStack, false);
                    int nextBack = PlateCarrierStorage.damageSideSoft(carrierStack, false, Math.max(1, Math.round(scaledSoft * 0.75F)));
                    if ((prevFront < carrierStack.getMaxDamage() && nextFront >= carrierStack.getMaxDamage())
                            || (prevBack < carrierStack.getMaxDamage() && nextBack >= carrierStack.getMaxDamage())) {
                        shattered = true;
                    }
                    dirty = true;
                }
                if (scaledPlate > 0 && carrier.supportsPlates()) {
                    for (int plateSlot : new int[]{PlateCarrierStorage.SLOT_FRONT, PlateCarrierStorage.SLOT_BACK}) {
                        ItemStack plateStack = PlateCarrierStorage.getPlate(carrierStack, plateSlot);
                        if (!plateStack.isEmpty() && plateStack.getItem() instanceof BallisticPlateItem && !isBroken(plateStack)
                                && plateStack.isDamageableItem() && plateStack.getMaxDamage() > 0) {
                            int plateMax = plateStack.getMaxDamage();
                            int nextDmg = (int) Math.min((long) plateMax, (long) plateStack.getDamageValue() + scaledPlate);
                            plateStack.setDamageValue(nextDmg);
                            PlateCarrierStorage.setPlate(carrierStack, plateSlot, plateStack);
                            if (nextDmg >= plateMax) {
                                shattered = true;
                            }
                            dirty = true;
                        }
                    }
                }
                if (dirty) {
                    ArmorSlotHelper.saveEquippedCarrier(carrierOwner, carrierStack);
                    if (carrierOwner instanceof BallisticDummyEntity linkedDummy) {
                        linkedDummy.syncEquippedGearFlags();
                    }
                    if (shattered) {
                        victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                                ModSounds.ARMOR_SHATTER.get(), SoundSource.PLAYERS, 0.85F, 0.86F);
                    }
                }
            }
        }

        if (scaledHelmet > 0) {
            LivingEntity helmetOwner = LinkedDummyTracker.resolveEffectiveHelmetOwner(victim);
            ItemStack helmetStack = ArmorSlotHelper.getEquippedHelmet(helmetOwner);
            if (helmetStack.getItem() instanceof TacticalHelmetItem && !isBroken(helmetStack)
                    && helmetStack.isDamageableItem() && helmetStack.getMaxDamage() > 0) {
                int helmetMax = helmetStack.getMaxDamage();
                int nextDamage = (int) Math.min((long) helmetMax, (long) helmetStack.getDamageValue() + scaledHelmet);
                helmetStack.setDamageValue(nextDamage);
                if (nextDamage >= helmetMax) {
                    if (!HelmetStorage.areElectronicsUsable(helmetStack)) {
                        TaskLightBlockManager.clearPlayerLight(helmetOwner.getUUID());
                    }
                    victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                            ModSounds.ARMOR_SHATTER.get(), SoundSource.PLAYERS, 0.85F, 0.96F);
                }
                ArmorSlotHelper.saveEquippedHelmet(helmetOwner, helmetStack);
                if (helmetOwner instanceof BallisticDummyEntity linkedDummy) {
                    linkedDummy.syncEquippedGearFlags();
                }
            }
        }
    }

    private static boolean isFrontBlast(DamageSource source, LivingEntity victim) {
        return isFrontBlastFromPos(source.getSourcePosition(), victim);
    }

    private static boolean isFrontBlastFromPos(@Nullable Vec3 srcPos, LivingEntity victim) {
        if (srcPos == null) {
            return true;
        }
        Vec3 look = victim.getLookAngle();
        Vec3 lookHoriz = new Vec3(look.x, 0.0, look.z);
        Vec3 toSource = new Vec3(srcPos.x - victim.getX(), 0.0, srcPos.z - victim.getZ());
        if (lookHoriz.lengthSqr() < 1.0E-5 || toSource.lengthSqr() < 1.0E-5) {
            return true;
        }
        return lookHoriz.normalize().dot(toSource.normalize()) >= 0.0;
    }

    private static boolean isBroken(ItemStack stack) {
        return stack.isEmpty() || (stack.isDamageableItem() && stack.getDamageValue() >= stack.getMaxDamage());
    }
}
