package com.taczbastion.blast;

import com.taczbastion.TaczBastionMod;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * 特种化学战剂与气雾伤害类型定义与无击退结算入口：
 * - 替代原版 {@code drown()} 与 {@code magic()}，避免化学窒息/毒气死亡播报“被淹死”或“被魔法杀死”；
 * - 统一抑制物理受击击退与速度冲量，保证中毒/窒息/酸蚀持续掉血不会把玩家弹跳打飞。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BlastDamageTypes {
    public static final ResourceKey<DamageType> CHEMICAL_TOXIN = key("chemical_toxin");
    public static final ResourceKey<DamageType> CHEMICAL_CHOKE = key("chemical_choke");
    public static final ResourceKey<DamageType> CHEMICAL_ACID = key("chemical_acid");
    public static final ResourceKey<DamageType> CHEMICAL_RIOT = key("chemical_riot");

    private static final ThreadLocal<Boolean> SUPPRESS_KNOCKBACK = new ThreadLocal<>();

    private BlastDamageTypes() {
    }

    private static ResourceKey<DamageType> key(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE,
                ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, name));
    }

    public static DamageSource create(Level level, ResourceKey<DamageType> key, @Nullable Entity attacker) {
        Holder<DamageType> holder = level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(key);
        return attacker != null ? new DamageSource(holder, attacker) : new DamageSource(holder);
    }

    public static DamageSource forGasProfile(
            Level level,
            GrenadeSpec.GasProfile profile,
            @Nullable Entity attacker
    ) {
        ResourceKey<DamageType> key = switch (profile) {
            case TOXIN_HEAVY -> CHEMICAL_TOXIN;
            case CHOKE_BURST -> CHEMICAL_CHOKE;
            case CORROSIVE_MIST -> CHEMICAL_ACID;
            case RIOT_DISORIENT, CS_TEAR, NONE -> CHEMICAL_RIOT;
        };
        return create(level, key, attacker);
    }

    public static boolean isChemicalDamage(@Nullable DamageSource source) {
        if (source == null) {
            return false;
        }
        return source.is(CHEMICAL_TOXIN)
                || source.is(CHEMICAL_CHOKE)
                || source.is(CHEMICAL_ACID)
                || source.is(CHEMICAL_RIOT);
    }

    /**
     * 对目标施加无击退、无竖直受击跃升的纯净化学伤害，并在结算后严格保持实体原有运动矢量。
     */
    public static boolean hurtWithoutKnockback(LivingEntity target, DamageSource source, float amount) {
        if (target == null || target.level().isClientSide || amount <= 0.0F) {
            return false;
        }
        Vec3 prevVel = target.getDeltaMovement();
        boolean prevImpulse = target.hasImpulse;
        boolean prevHurtMarked = target.hurtMarked;
        SUPPRESS_KNOCKBACK.set(Boolean.TRUE);
        boolean hurt;
        try {
            hurt = target.hurt(source, amount);
        } finally {
            SUPPRESS_KNOCKBACK.remove();
        }
        target.setDeltaMovement(prevVel);
        target.hasImpulse = prevImpulse;
        target.hurtMarked = prevHurtMarked;
        return hurt;
    }

    @SubscribeEvent
    public static void onLivingKnockBack(LivingKnockBackEvent event) {
        if (Boolean.TRUE.equals(SUPPRESS_KNOCKBACK.get())) {
            event.setCanceled(true);
        }
    }
}
