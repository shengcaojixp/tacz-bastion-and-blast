package com.taczbastion.workbench;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.taczbastion.registry.ModRecipes;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.crafting.CraftingHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 战术工作台数据驱动配方（type = tacz_bnb:workbench_crafting）：
 * 采用类 TACZ 的“材料 × 数量”无形状消耗逻辑，附带工作台归属、分类、阵营、T1~T4 分级及展示排序字段。
 */
public class TacticalWorkbenchRecipe implements Recipe<Container> {
    public record MaterialCost(Ingredient ingredient, int count) {
        public MaterialCost {
            if (count <= 0) {
                throw new IllegalArgumentException("Material count must be > 0");
            }
        }
    }

    private final ResourceLocation id;
    private final WorkbenchStation station;
    private final String category;
    private final String faction;
    private final int tier;
    private final int sortOrder;
    private final ItemStack result;
    private final List<MaterialCost> materials;

    public TacticalWorkbenchRecipe(
            ResourceLocation id,
            WorkbenchStation station,
            String category,
            String faction,
            int tier,
            int sortOrder,
            ItemStack result,
            List<MaterialCost> materials
    ) {
        this.id = id;
        this.station = station;
        this.category = category.toLowerCase(Locale.ROOT);
        this.faction = faction.toLowerCase(Locale.ROOT);
        this.tier = Math.max(1, Math.min(4, tier));
        this.sortOrder = sortOrder;
        this.result = result;
        this.materials = Collections.unmodifiableList(new ArrayList<>(materials));
    }

    public WorkbenchStation station() {
        return station;
    }

    public String category() {
        return category;
    }

    public String faction() {
        return faction;
    }

    public int tier() {
        return tier;
    }

    public int sortOrder() {
        return sortOrder;
    }

    public ItemStack resultTemplate() {
        return result;
    }

    public List<MaterialCost> materials() {
        return materials;
    }

    public static int countAvailable(Inventory inv, Ingredient ingredient) {
        int total = 0;
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack stack = inv.items.get(i);
            if (!stack.isEmpty() && ingredient.test(stack)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    public int maxCraftableBatches(Player player) {
        if (player == null) {
            return 0;
        }
        if (player.isCreative()) {
            return 64;
        }
        if (materials.isEmpty()) {
            return 64;
        }
        Inventory inv = player.getInventory();
        int maxBatches = 64;
        for (MaterialCost cost : materials) {
            int have = countAvailable(inv, cost.ingredient());
            maxBatches = Math.min(maxBatches, have / cost.count());
            if (maxBatches <= 0) {
                return 0;
            }
        }
        // 二次模拟扣料校验，防止多个原料条目存在重叠 Tag 时高估可制作批数
        while (maxBatches > 0 && !canConsume(inv, maxBatches)) {
            maxBatches--;
        }
        return maxBatches;
    }

    private boolean canConsume(Inventory inv, int batches) {
        if (batches <= 0) {
            return false;
        }
        int[] remainingCounts = new int[inv.items.size()];
        for (int i = 0; i < remainingCounts.length; i++) {
            ItemStack s = inv.items.get(i);
            remainingCounts[i] = s.isEmpty() ? 0 : s.getCount();
        }
        for (MaterialCost cost : materials) {
            int need = cost.count() * batches;
            for (int i = 0; i < remainingCounts.length && need > 0; i++) {
                if (remainingCounts[i] > 0 && cost.ingredient().test(inv.items.get(i))) {
                    int take = Math.min(need, remainingCounts[i]);
                    remainingCounts[i] -= take;
                    need -= take;
                }
            }
            if (need > 0) {
                return false;
            }
        }
        return true;
    }

    public boolean consumeMaterials(Inventory inv, int batches) {
        if (!canConsume(inv, batches)) {
            return false;
        }
        for (MaterialCost cost : materials) {
            int remaining = cost.count() * batches;
            for (int i = 0; i < inv.items.size() && remaining > 0; i++) {
                ItemStack stack = inv.items.get(i);
                if (!stack.isEmpty() && cost.ingredient().test(stack)) {
                    int take = Math.min(remaining, stack.getCount());
                    stack.shrink(take);
                    remaining -= take;
                }
            }
        }
        inv.setChanged();
        return true;
    }

    @Override
    public boolean matches(Container container, Level level) {
        return false;
    }

    @Override
    public ItemStack assemble(Container container, RegistryAccess registryAccess) {
        return result.copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResultItem(RegistryAccess registryAccess) {
        return result.copy();
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        NonNullList<Ingredient> list = NonNullList.create();
        for (MaterialCost cost : materials) {
            list.add(cost.ingredient());
        }
        return list;
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public ResourceLocation getId() {
        return id;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.WORKBENCH_CRAFTING_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return ModRecipes.WORKBENCH_CRAFTING_TYPE.get();
    }

    public static final class Serializer implements RecipeSerializer<TacticalWorkbenchRecipe> {
        @Override
        public TacticalWorkbenchRecipe fromJson(ResourceLocation recipeId, JsonObject json) {
            String stationStr = GsonHelper.getAsString(json, "station", "armor");
            WorkbenchStation station = WorkbenchStation.byId(stationStr);
            String category = GsonHelper.getAsString(json, "category", station.categories().get(0));
            String faction = GsonHelper.getAsString(json, "faction", "neutral");
            int tier = GsonHelper.getAsInt(json, "tier", 1);
            int sortOrder = GsonHelper.getAsInt(json, "sort_order", 1000);

            JsonObject resultObj = GsonHelper.getAsJsonObject(json, "result");
            ItemStack result = CraftingHelper.getItemStack(resultObj, true, true);
            if (result.isEmpty()) {
                throw new JsonParseException("Workbench recipe " + recipeId + " has empty result");
            }

            JsonArray matArr = GsonHelper.getAsJsonArray(json, "materials");
            List<MaterialCost> materials = new ArrayList<>(matArr.size());
            for (JsonElement el : matArr) {
                JsonObject matObj = GsonHelper.convertToJsonObject(el, "material");
                Ingredient ing = Ingredient.fromJson(matObj.get("ingredient"), false);
                int count = GsonHelper.getAsInt(matObj, "count", 1);
                if (ing.isEmpty() || count <= 0) {
                    throw new JsonParseException("Workbench recipe " + recipeId + " has invalid material entry");
                }
                materials.add(new MaterialCost(ing, count));
            }
            if (materials.isEmpty()) {
                throw new JsonParseException("Workbench recipe " + recipeId + " requires at least 1 material");
            }
            return new TacticalWorkbenchRecipe(recipeId, station, category, faction, tier, sortOrder, result, materials);
        }

        @Override
        public @Nullable TacticalWorkbenchRecipe fromNetwork(ResourceLocation recipeId, FriendlyByteBuf buf) {
            WorkbenchStation station = buf.readEnum(WorkbenchStation.class);
            String category = buf.readUtf(64);
            String faction = buf.readUtf(32);
            int tier = buf.readVarInt();
            int sortOrder = buf.readVarInt();
            ItemStack result = buf.readItem();
            int matSize = buf.readVarInt();
            List<MaterialCost> materials = new ArrayList<>(matSize);
            for (int i = 0; i < matSize; i++) {
                Ingredient ing = Ingredient.fromNetwork(buf);
                int count = buf.readVarInt();
                materials.add(new MaterialCost(ing, count));
            }
            return new TacticalWorkbenchRecipe(recipeId, station, category, faction, tier, sortOrder, result, materials);
        }

        @Override
        public void toNetwork(FriendlyByteBuf buf, TacticalWorkbenchRecipe recipe) {
            buf.writeEnum(recipe.station);
            buf.writeUtf(recipe.category, 64);
            buf.writeUtf(recipe.faction, 32);
            buf.writeVarInt(recipe.tier);
            buf.writeVarInt(recipe.sortOrder);
            buf.writeItem(recipe.result);
            buf.writeVarInt(recipe.materials.size());
            for (MaterialCost cost : recipe.materials) {
                cost.ingredient().toNetwork(buf);
                buf.writeVarInt(cost.count());
            }
        }
    }
}
