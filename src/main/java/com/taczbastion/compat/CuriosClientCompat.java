package com.taczbastion.compat;

import com.taczbastion.client.renderer.TacticalCurioRenderer;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.registry.ModItems;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import top.theillusivec4.curios.client.gui.CuriosScreen;

import java.lang.reflect.Field;

/**
 * 客户端 Curios 可选兼容桥接：仅在确认已加载 Curios 时由 ClientSetup / CuriosArmorButtonHandler 调用。
 */
public final class CuriosClientCompat {
    @Nullable
    private static final Class<?> CURIOS_SCREEN_V2_CLASS;
    @Nullable
    private static final Field CURIOS_V2_PANEL_WIDTH_FIELD;

    static {
        Class<?> v2Class = null;
        Field widthField = null;
        try {
            v2Class = Class.forName("top.theillusivec4.curios.client.gui.CuriosScreenV2");
            widthField = v2Class.getField("panelWidth");
        } catch (Throwable ignored) {
            // Curios 5.0–5.3 无 CuriosScreenV2，安全回退到 CuriosScreen
        }
        CURIOS_SCREEN_V2_CLASS = v2Class;
        CURIOS_V2_PANEL_WIDTH_FIELD = widthField;
    }

    private CuriosClientCompat() {
    }

    public static void registerCurioRenderers() {
        for (RegistryObject<Item> entry : ModItems.ITEMS.getEntries()) {
            Item item = entry.get();
            if (item instanceof TacticalHelmetItem helmet) {
                CuriosRendererRegistry.register(item,
                        () -> new TacticalCurioRenderer(helmet.getModelKey(), TacticalCurioRenderer.AttachType.HEAD));
            } else if (item instanceof PlateCarrierItem carrier) {
                CuriosRendererRegistry.register(item,
                        () -> new TacticalCurioRenderer(carrier.getModelKey(), TacticalCurioRenderer.AttachType.BODY));
            } else if (item instanceof ChestRigItem) {
                String modelKey = entry.getId().getPath();
                CuriosRendererRegistry.register(item,
                        () -> new TacticalCurioRenderer(modelKey, TacticalCurioRenderer.AttachType.CHEST_RIG));
            }
        }
    }

    public static void ensureRenderersLoaded() {
        if (CuriosRendererRegistry.getRenderer(ModItems.JPC_2_0.get()).isEmpty()) {
            CuriosRendererRegistry.load();
        }
    }

    public static boolean isCuriosScreen(Screen screen) {
        return (CURIOS_SCREEN_V2_CLASS != null && CURIOS_SCREEN_V2_CLASS.isInstance(screen))
                || screen instanceof CuriosScreen;
    }

    public static int getToggleButtonX(Screen screen, int btnWidth) {
        if (CURIOS_SCREEN_V2_CLASS != null && CURIOS_SCREEN_V2_CLASS.isInstance(screen)
                && screen instanceof AbstractContainerScreen<?> containerScreen) {
            int panelWidth = 0;
            if (CURIOS_V2_PANEL_WIDTH_FIELD != null) {
                try {
                    panelWidth = CURIOS_V2_PANEL_WIDTH_FIELD.getInt(screen);
                } catch (Throwable ignored) {
                    panelWidth = 0;
                }
            }
            return containerScreen.getGuiLeft() - Math.max(panelWidth, btnWidth);
        }
        if (screen instanceof CuriosScreen v1) {
            return v1.getGuiLeft() - btnWidth;
        }
        return 0;
    }

    public static int getToggleButtonY(Screen screen) {
        if (CURIOS_SCREEN_V2_CLASS != null && CURIOS_SCREEN_V2_CLASS.isInstance(screen)
                && screen instanceof AbstractContainerScreen<?> containerScreen) {
            return containerScreen.getGuiTop() - 18;
        }
        if (screen instanceof CuriosScreen v1) {
            return v1.getGuiTop() - 18;
        }
        return 0;
    }
}
