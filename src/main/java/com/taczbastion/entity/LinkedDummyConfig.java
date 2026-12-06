package com.taczbastion.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * 痛感链接测试人偶的绑定与反馈参数配置。
 */
public record LinkedDummyConfig(
        @Nullable UUID targetUuid,
        String targetName,
        int delayMs,
        int damageScalePct,
        float maxDamageCap,
        int feedbackMode,
        boolean nonLethal,
        boolean forwardNonGunHits
) {
    public static final String TAG_LINK_CONFIG = "tacz_bnb_link_config";

    public static final int MODE_FEEDBACK_ONLY = 0;
    public static final int MODE_SCALED_AND_FEEDBACK = 1;
    public static final int MODE_DAMAGE_ONLY = 2;

    public static LinkedDummyConfig defaults() {
        return new LinkedDummyConfig(null, "", 0, 50, 10.0F, MODE_SCALED_AND_FEEDBACK, true, true);
    }

    public LinkedDummyConfig clamped() {
        int clampedDelay = Math.max(0, Math.min(5000, delayMs));
        int clampedScale = Math.max(0, Math.min(200, damageScalePct));
        float safeCap = Float.isFinite(maxDamageCap) ? maxDamageCap : 10.0F;
        float clampedCap = Math.max(0.0F, Math.min(100.0F, safeCap));
        int clampedMode = Math.max(MODE_FEEDBACK_ONLY, Math.min(MODE_DAMAGE_ONLY, feedbackMode));
        String safeName = targetName == null ? "" : (targetName.length() > 64 ? targetName.substring(0, 64) : targetName);
        return new LinkedDummyConfig(
                targetUuid,
                safeName,
                clampedDelay,
                clampedScale,
                clampedCap,
                clampedMode,
                nonLethal,
                forwardNonGunHits
        );
    }

    public boolean hasTarget() {
        return targetUuid != null;
    }

    public LinkedDummyConfig withoutTarget() {
        return new LinkedDummyConfig(
                null, "", delayMs, damageScalePct, maxDamageCap, feedbackMode, nonLethal, forwardNonGunHits
        ).clamped();
    }

    /**
     * 仅创造模式管理员（Creative + OP>=2）允许绑定其他玩家；
     * 生存/冒险模式下（即使通过指令或漏洞获取物品）严格只允许绑定自己。
     */
    public static boolean canBindOthers(@Nullable Player player) {
        return player != null && player.isCreative() && player.hasPermissions(2);
    }

    public CompoundTag toNbt() {
        LinkedDummyConfig c = clamped();
        CompoundTag tag = new CompoundTag();
        if (c.targetUuid != null) {
            tag.putUUID("targetUuid", c.targetUuid);
        }
        tag.putString("targetName", c.targetName);
        tag.putInt("delayMs", c.delayMs);
        tag.putInt("damageScalePct", c.damageScalePct);
        tag.putFloat("maxDamageCap", c.maxDamageCap);
        tag.putInt("feedbackMode", c.feedbackMode);
        tag.putBoolean("nonLethal", c.nonLethal);
        tag.putBoolean("forwardNonGunHits", c.forwardNonGunHits);
        return tag;
    }

    public static LinkedDummyConfig fromNbt(@Nullable CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return defaults();
        }
        UUID uuid = tag.hasUUID("targetUuid") ? tag.getUUID("targetUuid") : null;
        String name = tag.getString("targetName");
        int delay = tag.contains("delayMs") ? tag.getInt("delayMs") : 0;
        int scale = tag.contains("damageScalePct") ? tag.getInt("damageScalePct") : 50;
        float cap = tag.contains("maxDamageCap") ? tag.getFloat("maxDamageCap") : 10.0F;
        int mode = tag.contains("feedbackMode") ? tag.getInt("feedbackMode") : MODE_SCALED_AND_FEEDBACK;
        boolean nonLethal = !tag.contains("nonLethal") || tag.getBoolean("nonLethal");
        boolean forwardNonGun = !tag.contains("forwardNonGunHits") || tag.getBoolean("forwardNonGunHits");
        return new LinkedDummyConfig(uuid, name, delay, scale, cap, mode, nonLethal, forwardNonGun).clamped();
    }

    public void writeToBuf(FriendlyByteBuf buf) {
        LinkedDummyConfig c = clamped();
        buf.writeBoolean(c.targetUuid != null);
        if (c.targetUuid != null) {
            buf.writeUUID(c.targetUuid);
        }
        buf.writeUtf(c.targetName, 64);
        buf.writeInt(c.delayMs);
        buf.writeInt(c.damageScalePct);
        buf.writeFloat(c.maxDamageCap);
        buf.writeInt(c.feedbackMode);
        buf.writeBoolean(c.nonLethal);
        buf.writeBoolean(c.forwardNonGunHits);
    }

    public static LinkedDummyConfig readFromBuf(FriendlyByteBuf buf) {
        boolean hasUuid = buf.readBoolean();
        UUID uuid = hasUuid ? buf.readUUID() : null;
        String name = buf.readUtf(64);
        int delay = buf.readInt();
        int scale = buf.readInt();
        float cap = buf.readFloat();
        int mode = buf.readInt();
        boolean nonLethal = buf.readBoolean();
        boolean forwardNonGun = buf.readBoolean();
        return new LinkedDummyConfig(uuid, name, delay, scale, cap, mode, nonLethal, forwardNonGun).clamped();
    }
}
