package com.taczbastion.api.event;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;

/**
 * 战地快速补充/替换防弹插板事件（在 {@code MinecraftForge.EVENT_BUS} 服务端触发），
 * 方便附属模组拦截插板条件、替换装入物品或触发额外技能/音效效果。
 */
public abstract class PlateInsertEvent extends Event {
    private final Player player;
    private final ItemStack carrier;
    private final ItemStack previousPlate;

    protected PlateInsertEvent(Player player, ItemStack carrier, ItemStack previousPlate) {
        this.player = player;
        this.carrier = carrier;
        this.previousPlate = previousPlate;
    }

    public Player getPlayer() {
        return player;
    }

    public ItemStack getCarrier() {
        return carrier;
    }

    public ItemStack getPreviousPlate() {
        return previousPlate;
    }

    /** 插板正式写入防弹衣前触发，可取消或替换即将装入的插板。 */
    @Cancelable
    public static class Pre extends PlateInsertEvent {
        private ItemStack newPlate;

        public Pre(Player player, ItemStack carrier, ItemStack previousPlate, ItemStack newPlate) {
            super(player, carrier, previousPlate);
            this.newPlate = newPlate;
        }

        public ItemStack getNewPlate() {
            return newPlate;
        }

        public void setNewPlate(ItemStack newPlate) {
            this.newPlate = newPlate;
        }
    }

    /** 插板成功写入防弹衣后触发。 */
    public static class Post extends PlateInsertEvent {
        private final ItemStack installedPlate;

        public Post(Player player, ItemStack carrier, ItemStack previousPlate, ItemStack installedPlate) {
            super(player, carrier, previousPlate);
            this.installedPlate = installedPlate;
        }

        public ItemStack getInstalledPlate() {
            return installedPlate;
        }
    }
}
