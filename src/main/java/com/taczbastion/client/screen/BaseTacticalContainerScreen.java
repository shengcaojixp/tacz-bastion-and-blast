package com.taczbastion.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

/**
 * Shared procedural tactical GUI renderer so held-item menus render crisp slot frames
 * without requiring separate sprite sheets per layout.
 */
public abstract class BaseTacticalContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    protected BaseTacticalContainerScreen(T menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 176;
        this.imageHeight = 154;
        this.inventoryLabelY = 60;
        this.titleLabelY = 6;
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(guiGraphics);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        renderTooltip(guiGraphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        // Outer border and dark tactical panel
        guiGraphics.fill(x, y, x + imageWidth, y + imageHeight, 0xFF1A1D21);
        guiGraphics.fill(x + 2, y + 2, x + imageWidth - 2, y + imageHeight - 2, 0xFF2B3038);
        // Header bar accent
        guiGraphics.fill(x + 2, y + 2, x + imageWidth - 2, y + 18, 0xFF22272E);
        guiGraphics.fill(x + 2, y + 18, x + imageWidth - 2, y + 19, 0xFF4B5563);

        for (Slot slot : this.menu.slots) {
            drawSlotFrame(guiGraphics, x + slot.x - 1, y + slot.y - 1);
        }
    }

    public static void drawSlotFrame(GuiGraphics guiGraphics, int slotX, int slotY) {
        guiGraphics.fill(slotX, slotY, slotX + 18, slotY + 18, 0xFF15181C);
        guiGraphics.fill(slotX + 1, slotY + 1, slotX + 17, slotY + 17, 0xFF3A414C);
    }
}
