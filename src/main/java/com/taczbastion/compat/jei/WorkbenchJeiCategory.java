package com.taczbastion.compat.jei;

import com.taczbastion.client.screen.TacticalUiWidgets;
import com.taczbastion.workbench.TacticalWorkbenchRecipe;
import com.taczbastion.workbench.WorkbenchStation;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * JEI 专属配方分类：展示护具装配台与军械爆破工作台的多原料清单、档位与阵营信息。
 */
public final class WorkbenchJeiCategory implements IRecipeCategory<TacticalWorkbenchRecipe> {
    public static final int WIDTH = 166;
    public static final int HEIGHT = 68;
    private static final int MAX_VISIBLE_MATERIALS = 8;

    private final RecipeType<TacticalWorkbenchRecipe> recipeType;
    private final WorkbenchStation station;
    private final Component title;
    private final IDrawable background;
    private final IDrawable icon;

    public WorkbenchJeiCategory(
            IGuiHelper guiHelper,
            RecipeType<TacticalWorkbenchRecipe> recipeType,
            WorkbenchStation station,
            Item catalystItem
    ) {
        this.recipeType = recipeType;
        this.station = station;
        this.title = Component.translatable(station.titleKey());
        this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
        this.icon = guiHelper.createDrawableItemStack(new ItemStack(catalystItem));
    }

    @Override
    public RecipeType<TacticalWorkbenchRecipe> getRecipeType() {
        return this.recipeType;
    }

    @Override
    public Component getTitle() {
        return this.title;
    }

    @Override
    public int getWidth() {
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @SuppressWarnings("removal")
    @Override
    public IDrawable getBackground() {
        return this.background;
    }

    @Override
    public IDrawable getIcon() {
        return this.icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, TacticalWorkbenchRecipe recipe, IFocusGroup focuses) {
        List<TacticalWorkbenchRecipe.MaterialCost> mats = recipe.materials();
        int visibleCount = Math.min(MAX_VISIBLE_MATERIALS, mats.size());
        for (int i = 0; i < visibleCount; i++) {
            TacticalWorkbenchRecipe.MaterialCost cost = mats.get(i);
            ItemStack[] rawItems = cost.ingredient().getItems();
            if (rawItems.length == 0) {
                continue;
            }
            List<ItemStack> countedStacks = new ArrayList<>(rawItems.length);
            for (ItemStack raw : rawItems) {
                if (!raw.isEmpty()) {
                    countedStacks.add(raw.copyWithCount(cost.count()));
                }
            }
            if (!countedStacks.isEmpty()) {
                int sx = computeSlotX(i, visibleCount);
                int sy = computeSlotY(i, visibleCount);
                builder.addSlot(RecipeIngredientRole.INPUT, sx, sy).addItemStacks(countedStacks);
            }
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, 134, 31).addItemStack(recipe.resultTemplate().copy());
    }

    @Override
    public void draw(TacticalWorkbenchRecipe recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        int stationAccent = this.station == WorkbenchStation.ORDNANCE ? 0xFFF59E0B : 0xFF38BDF8;
        int tierColor = tierAccent(recipe.tier());

        // 深空战术卡片底板与页眉
        g.fill(0, 0, WIDTH, HEIGHT, 0xEE0B121B);
        TacticalUiWidgets.drawOutline(g, 0, 0, WIDTH, HEIGHT, 0xFF1E3A4C);
        g.fill(1, 1, WIDTH - 1, 16, 0xFF102030);
        g.fill(1, 1, 3, 16, stationAccent);
        g.fill(1, 16, WIDTH - 1, 17, 0x661E3A4C);

        Font font = Minecraft.getInstance().font;
        String metaTag = buildMetaTag(recipe);
        Component leftTag = TacticalUiWidgets.uiText(metaTag).withStyle(s -> s.withColor(tierColor));
        g.drawString(font, leftTag, 6, 4, tierColor, false);

        int leftW = font.width(leftTag);
        int maxCatW = Math.max(24, WIDTH - 12 - leftW - 8);
        Component catText = TacticalUiWidgets.trimUiToWidth(
                font,
                Component.translatable("gui.tacz_bnb.workbench.cat." + recipe.category()),
                maxCatW
        );
        int catW = font.width(catText);
        g.drawString(font, catText, WIDTH - 6 - catW, 4, 0xFF94A3B8, false);

        // 输入材料 18x18 凹槽
        int visibleCount = Math.min(MAX_VISIBLE_MATERIALS, recipe.materials().size());
        for (int i = 0; i < visibleCount; i++) {
            int sx = computeSlotX(i, visibleCount);
            int sy = computeSlotY(i, visibleCount);
            g.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xCC070D14);
            TacticalUiWidgets.drawOutline(g, sx - 1, sy - 1, 18, 18, 0xFF23394D);
        }

        // 指向箭头
        int arrowCol = (stationAccent & 0x00FFFFFF) | 0xAA000000;
        g.fill(92, 38, 114, 40, arrowCol);
        g.fill(112, 36, 114, 42, arrowCol);
        g.fill(114, 37, 116, 41, arrowCol);
        g.fill(116, 38, 118, 40, arrowCol);

        // 右侧 24x24 成品突出框与角标
        g.fill(130, 27, 154, 51, 0xDD070D14);
        TacticalUiWidgets.drawOutline(g, 130, 27, 24, 24, (tierColor & 0x00FFFFFF) | 0x99000000);
        TacticalUiWidgets.drawCornerBrackets(g, 130, 27, 24, 24, 3, tierColor);
    }

    private static int computeSlotX(int index, int totalCount) {
        boolean compact4Col = totalCount > 6;
        int cols = compact4Col ? 4 : 3;
        int startX = compact4Col ? 6 : 8;
        int stepX = compact4Col ? 20 : 22;
        return startX + (index % cols) * stepX;
    }

    private static int computeSlotY(int index, int totalCount) {
        int cols = totalCount > 6 ? 4 : 3;
        return 21 + (index / cols) * 21;
    }

    private static int tierAccent(int tier) {
        return switch (tier) {
            case 2 -> 0xFF38BDF8;
            case 3 -> 0xFFC084FC;
            case 4 -> 0xFFF59E0B;
            default -> 0xFF94A3B8;
        };
    }

    private static String buildMetaTag(TacticalWorkbenchRecipe recipe) {
        String fac = recipe.faction();
        if ("us".equals(fac) || "ru".equals(fac) || "cn".equals(fac)) {
            return "T" + recipe.tier() + " · " + Component.translatable("gui.tacz_bnb.workbench.faction." + fac).getString();
        }
        return "T" + recipe.tier();
    }
}
