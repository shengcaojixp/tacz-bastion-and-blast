package com.taczbastion.api.event;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.Event;
import org.jetbrains.annotations.Nullable;

/**
 * TACZ 子弹命中并经由 Bastion 护具/插板减伤结算后触发（在 {@code MinecraftForge.EVENT_BUS} 服务端触发）。
 * 附属模组可监听本事件读取命中方位、穿甲率与减伤前后伤害，并二次调整最终伤害。
 */
public class BastionBallisticHitEvent extends Event {
    private final LivingEntity victim;
    @Nullable
    private final Entity attacker;
    private final boolean headshot;
    private final boolean frontHit;
    private final float armorIgnore;
    private final float rawDamage;
    private float finalDamage;

    public BastionBallisticHitEvent(
            LivingEntity victim,
            @Nullable Entity attacker,
            boolean headshot,
            boolean frontHit,
            float armorIgnore,
            float rawDamage,
            float finalDamage
    ) {
        this.victim = victim;
        this.attacker = attacker;
        this.headshot = headshot;
        this.frontHit = frontHit;
        this.armorIgnore = armorIgnore;
        this.rawDamage = rawDamage;
        this.finalDamage = finalDamage;
    }

    public LivingEntity getVictim() {
        return victim;
    }

    @Nullable
    public Entity getAttacker() {
        return attacker;
    }

    public boolean isHeadshot() {
        return headshot;
    }

    public boolean isFrontHit() {
        return frontHit;
    }

    public float getArmorIgnore() {
        return armorIgnore;
    }

    public float getRawDamage() {
        return rawDamage;
    }

    public float getFinalDamage() {
        return finalDamage;
    }

    public void setFinalDamage(float finalDamage) {
        this.finalDamage = Math.max(0.0F, finalDamage);
    }
}
