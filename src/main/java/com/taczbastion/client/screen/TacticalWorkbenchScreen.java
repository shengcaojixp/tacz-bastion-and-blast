package com.taczbastion.client.screen;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.BastionConfig;
import com.taczbastion.blast.BlastItems;
import com.taczbastion.client.WorkbenchCameraController;
import com.taczbastion.client.renderer.TacticalGeoItemRenderer;
import com.taczbastion.network.BastionNetwork;
import com.taczbastion.registry.ModItems;
import com.taczbastion.registry.ModRecipes;
import com.taczbastion.workbench.ArmorWorkbenchBlock;
import com.taczbastion.workbench.OrdnanceWorkbenchBlock;
import com.taczbastion.workbench.TacticalWorkbenchMenu;
import com.taczbastion.workbench.TacticalWorkbenchRecipe;
import com.taczbastion.workbench.WorkbenchStation;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 战术护具装配台 & 军械爆破工作台客户端终端界面：
 * - 支持「实景沉浸模式」（镜头聚焦工作台 + 右侧透视微倾全息面板 + 真实台面 3D 放样与联机同步）
 *   以及一键切换「经典平面模式」（居中大面板，保留无遮挡快速批量打造）。
 */
public class TacticalWorkbenchScreen extends AbstractContainerScreen<TacticalWorkbenchMenu> {
    // 经典模式尺寸
    private static final int PANEL_W = 372;
    private static final int PANEL_H = 232;
    private static final int GRID_X = 8;
    private static final int GRID_Y = 58;
    private static final int COLS = 6;
    private static final int ROWS = 5;
    private static final int CELL = 30;
    private static final int GAP = 2;
    private static final int SCROLLBAR_X = GRID_X + COLS * (CELL + GAP) + 1;
    private static final int SCROLLBAR_W = 5;
    private static final int GRID_H = ROWS * (CELL + GAP) - GAP;

    private static final int RIGHT_X = 216;
    private static final int STAGE_X = 218;
    private static final int STAGE_Y = 59;
    private static final int STAGE_W = 146;
    private static final int STAGE_H = 62;

    // 实景全息模式尺寸（锚定屏幕右侧）
    private static final int HOLO_W = 224;
    private static final int HOLO_COLS = 6;
    private static final int HOLO_ROWS = 3;
    private static final int HOLO_CELL = 31;
    private static final int HOLO_GAP = 2;
    private static final int HOLO_GRID_X = 10;
    private static final int HOLO_GRID_Y = 70;
    private static final int HOLO_GRID_H = HOLO_ROWS * (HOLO_CELL + HOLO_GAP) - HOLO_GAP; // 97
    private static final int HOLO_SCROLLBAR_X = HOLO_GRID_X + HOLO_COLS * (HOLO_CELL + HOLO_GAP) + 1; // 209
    private static final int HOLO_SCROLLBAR_W = 5;

    private static final long DRAG_SYNC_INTERVAL_MS = 150L;

    private static final int COL_BG_CARD = 0xFF111722;
    private static final int COL_BG_CARD_HOVER = 0xFF1A2636;
    private static final int COL_BG_CARD_SEL = 0xFF1B364D;
    private static final int COL_CYAN = 0xFF38BDF8;
    private static final int COL_GREEN = 0xFF22C55E;
    private static final int COL_RED = 0xFFEF4444;
    private static final int COL_AMBER = 0xFFF59E0B;
    private static final int COL_TEXT = 0xFFF1F5F9;
    private static final int COL_MUTED = 0xFF94A3B8;

    private record PillRect(int x, int y, int w, int h, String key, Component label, int accentColor, ItemStack icon) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<TacticalWorkbenchRecipe> allStationRecipes = new ArrayList<>();
    private final List<TacticalWorkbenchRecipe> filteredRecipes = new ArrayList<>();
    private final List<PillRect> categoryTabs = new ArrayList<>();
    private final List<PillRect> factionPills = new ArrayList<>();
    private final List<PillRect> tierPills = new ArrayList<>();

    private final List<PillRect> holoCategoryTabs = new ArrayList<>();
    private final List<PillRect> holoFactionPills = new ArrayList<>();
    private final List<PillRect> holoTierPills = new ArrayList<>();
    private final HologramPanelTransform holoTransform = new HologramPanelTransform();
    private final WorkbenchCalloutOverlay calloutOverlay = new WorkbenchCalloutOverlay();
    private final double[] mappedCursor = new double[2];

    private boolean immersiveMode;
    private int holoX = 0;
    private int holoY = 0;
    private int holoH = 232;

    @Nullable
    private TacticalWorkbenchRecipe hoveredHoloRecipe = null;
    @Nullable
    private Component hoveredHoloMaterialHint = null;
    private int hoveredHoloMaterialAccent = COL_CYAN;

    private EditBox searchBox;
    private String selectedCategory = "all";
    private String selectedFaction = "all";
    private int selectedTier = 0; // 0 = ALL, 1..4
    private boolean craftableOnly = false;
    private String lastQuery = "";

    private int scrollRow = 0;
    private boolean draggingScrollbar = false;
    private TacticalWorkbenchRecipe selectedRecipe = null;
    private ItemStack hoveredTooltipStack = ItemStack.EMPTY;
    private long lastInvSignature = Long.MIN_VALUE;
    private int lastRecipeCount = -1;

    private float previewYaw = -24.0F;
    private float previewPitch = 0.0F;
    private boolean draggingPreview = false;
    private boolean autoRotate = true;
    private long lastFrameMs = 0L;

    @Nullable
    private ResourceLocation lastSyncedRecipeId = null;
    private long lastDragSyncMs = 0L;

    private Component feedbackMsg = null;
    private int feedbackColor = COL_GREEN;
    private long feedbackExpireMs = 0L;

    public TacticalWorkbenchScreen(TacticalWorkbenchMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = PANEL_W;
        this.imageHeight = PANEL_H;
        this.immersiveMode = BastionConfig.isImmersiveWorkbenchCamera();
    }

    public boolean isImmersiveMode() {
        return this.immersiveMode;
    }

    public int getHoloX() {
        return this.holoX;
    }

    public int getHoloY() {
        return this.holoY;
    }

    public int getHoloW() {
        return HOLO_W;
    }

    public int getHoloH() {
        return this.holoH;
    }

    public WorkbenchStation getStation() {
        return this.menu.getStation();
    }

    public static void onServerFeedback(int containerId, int craftedCount, boolean success) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TacticalWorkbenchScreen screen && screen.getMenu().containerId == containerId) {
            screen.applyServerFeedback(craftedCount, success);
        }
    }

    private void applyServerFeedback(int craftedCount, boolean success) {
        if (success && craftedCount > 0) {
            this.feedbackMsg = Component.translatable("gui.tacz_bnb.workbench.crafted", craftedCount);
            this.feedbackColor = COL_GREEN;
            WorkbenchCameraController.triggerLocalCraftPulse();
        } else {
            this.feedbackMsg = Component.translatable("gui.tacz_bnb.workbench.missing_materials");
            this.feedbackColor = COL_RED;
        }
        this.feedbackExpireMs = Util.getMillis() + 2200L;
        if (craftableOnly) {
            rebuildFilteredList();
        }
    }

    @Override
    protected void init() {
        super.init();
        this.leftPos = (this.width - PANEL_W) / 2;
        this.topPos = (this.height - PANEL_H) / 2;
        this.holoH = Math.min(234, Math.max(214, this.height - 10));
        this.holoX = this.width - HOLO_W - 10;
        this.holoY = (this.height - this.holoH) / 2;

        String prevText = this.searchBox != null ? this.searchBox.getValue() : "";
        boolean prevFocused = this.searchBox != null && this.searchBox.isFocused();
        this.searchBox = new EditBox(
                this.font,
                this.leftPos + PANEL_W - 150,
                this.topPos + 6,
                108,
                10,
                Component.translatable("gui.tacz_bnb.workbench.search")
        ) {
            @Override
            public void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
                if (!TacticalWorkbenchScreen.this.immersiveMode) {
                    super.renderWidget(guiGraphics, mouseX, mouseY, partialTick);
                }
            }
        };
        this.searchBox.setMaxLength(40);
        this.searchBox.setBordered(false);
        this.searchBox.setTextColor(COL_TEXT);
        this.searchBox.setFormatter((str, idx) -> FormattedCharSequence.forward(str, TacticalUiWidgets.UI_STYLE));
        this.searchBox.setHint(TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.workbench.search_hint")).withStyle(ChatFormatting.DARK_GRAY));
        this.searchBox.setValue(prevText);
        this.searchBox.setFocused(prevFocused);
        if (prevFocused) {
            this.setFocused(this.searchBox);
        }
        this.searchBox.setResponder(q -> {
            if (!q.equals(lastQuery)) {
                lastQuery = q;
                scrollRow = 0;
                rebuildFilteredList();
            }
        });
        this.addRenderableWidget(this.searchBox);

        loadStationRecipes();
        buildHeaderControls();
        rebuildFilteredList();
        this.lastRecipeCount = this.allStationRecipes.size();
        this.lastInvSignature = (this.minecraft != null && this.minecraft.player != null)
                ? computeInventorySignature(this.minecraft.player.getInventory())
                : 0L;

        if (this.immersiveMode) {
            this.calloutOverlay.reset();
            WorkbenchCameraController.openSession(
                    this.menu.getBlockPos(),
                    this.menu.getStation(),
                    resolveBenchFacing()
            );
        }
        pushPreviewState(true);
    }

    @Override
    public void onClose() {
        this.calloutOverlay.reset();
        clearPreviewState();
        WorkbenchCameraController.beginExit();
        super.onClose();
    }

    @Override
    public void removed() {
        clearPreviewState();
        WorkbenchCameraController.beginExit();
        super.removed();
    }

    private Direction resolveBenchFacing() {
        if (this.minecraft != null && this.minecraft.level != null) {
            BlockPos pos = this.menu.getBlockPos();
            BlockState state = this.minecraft.level.getBlockState(pos);
            if (state.hasProperty(ArmorWorkbenchBlock.FACING)) {
                return state.getValue(ArmorWorkbenchBlock.FACING);
            }
            if (state.hasProperty(OrdnanceWorkbenchBlock.FACING)) {
                return state.getValue(OrdnanceWorkbenchBlock.FACING);
            }
        }
        return Direction.NORTH;
    }

    private void clearPreviewState() {
        WorkbenchCameraController.clearLocalPreview();
        if (this.lastSyncedRecipeId != null && this.minecraft != null && this.minecraft.getConnection() != null) {
            this.lastSyncedRecipeId = null;
            BastionNetwork.sendWorkbenchPreview(this.menu.containerId, null, this.previewYaw, this.previewPitch);
        }
    }

    private void pushPreviewState(boolean sendNetwork) {
        ItemStack stack = selectedRecipe != null ? selectedRecipe.resultTemplate() : ItemStack.EMPTY;
        if (this.immersiveMode) {
            WorkbenchCameraController.updateLocalPreview(stack, this.previewYaw, this.previewPitch);
        }
        if (sendNetwork && this.minecraft != null && this.minecraft.getConnection() != null) {
            ResourceLocation recipeId = selectedRecipe != null ? selectedRecipe.getId() : null;
            boolean changed = !java.util.Objects.equals(recipeId, this.lastSyncedRecipeId);
            long now = Util.getMillis();
            if (changed || now - this.lastDragSyncMs >= DRAG_SYNC_INTERVAL_MS) {
                this.lastSyncedRecipeId = recipeId;
                this.lastDragSyncMs = now;
                BastionNetwork.sendWorkbenchPreview(this.menu.containerId, recipeId, this.previewYaw, this.previewPitch);
            }
        }
    }

    private void toggleWorkbenchMode() {
        this.immersiveMode = !this.immersiveMode;
        BastionConfig.setImmersiveWorkbenchCamera(this.immersiveMode);
        this.draggingScrollbar = false;
        this.draggingPreview = false;
        if (this.immersiveMode) {
            this.autoRotate = true;
            this.previewPitch = 0.0F;
            this.calloutOverlay.reset();
            WorkbenchCameraController.openSession(
                    this.menu.getBlockPos(),
                    this.menu.getStation(),
                    resolveBenchFacing()
            );
            pushPreviewState(true);
        } else {
            WorkbenchCameraController.beginExit();
            this.previewPitch = 14.0F;
            this.previewYaw = -28.0F;
            this.autoRotate = true;
        }
        this.scrollRow = Mth.clamp(this.scrollRow, 0, getMaxScrollRow());
        playClickSound();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        Minecraft mc = this.minecraft;
        if (mc == null || mc.level == null) {
            return;
        }
        WorkbenchStation station = this.menu.getStation();
        int stationRecipeCount = 0;
        for (TacticalWorkbenchRecipe r : mc.level.getRecipeManager().getAllRecipesFor(ModRecipes.WORKBENCH_CRAFTING_TYPE.get())) {
            if (r.station() == station) {
                stationRecipeCount++;
            }
        }
        boolean dirty = false;
        if (stationRecipeCount != lastRecipeCount) {
            lastRecipeCount = stationRecipeCount;
            loadStationRecipes();
            dirty = true;
        }
        if (mc.player != null) {
            long sig = computeInventorySignature(mc.player.getInventory());
            if (sig != lastInvSignature) {
                lastInvSignature = sig;
                if (craftableOnly) {
                    dirty = true;
                }
            }
        }
        if (dirty) {
            rebuildFilteredList();
        }
    }

    private static long computeInventorySignature(Inventory inv) {
        long h = 1469598103934665603L;
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack s = inv.items.get(i);
            int code = s.isEmpty() ? 0 : (System.identityHashCode(s.getItem()) * 31 + s.getCount());
            h = (h ^ code) * 1099511628211L;
        }
        return h;
    }

    private void loadStationRecipes() {
        allStationRecipes.clear();
        Minecraft mc = this.minecraft;
        if (mc == null || mc.level == null) {
            return;
        }
        WorkbenchStation station = this.menu.getStation();
        List<String> order = station.categories();
        List<TacticalWorkbenchRecipe> loaded = mc.level.getRecipeManager()
                .getAllRecipesFor(ModRecipes.WORKBENCH_CRAFTING_TYPE.get());
        for (TacticalWorkbenchRecipe recipe : loaded) {
            if (recipe.station() == station) {
                allStationRecipes.add(recipe);
            }
        }
        allStationRecipes.sort(
                Comparator.comparingInt((TacticalWorkbenchRecipe r) -> {
                    int idx = order.indexOf(r.category());
                    return idx >= 0 ? idx : 99;
                })
                .thenComparingInt(TacticalWorkbenchRecipe::tier)
                .thenComparingInt(TacticalWorkbenchRecipe::sortOrder)
                .thenComparing(r -> r.getId().toString())
        );
    }

    private void buildHeaderControls() {
        categoryTabs.clear();
        factionPills.clear();
        tierPills.clear();
        holoCategoryTabs.clear();
        holoFactionPills.clear();
        holoTierPills.clear();

        WorkbenchStation station = this.menu.getStation();
        List<String> cats = new ArrayList<>();
        cats.add("all");
        cats.addAll(station.categories());

        // 1. 经典模式控件
        int totalW = PANEL_W - 16;
        int gap = 2;
        int count = cats.size();
        int usableW = totalW - gap * (count - 1);
        int tabW = usableW / count;
        int rem = usableW % count;
        int cx = 8;
        for (int i = 0; i < count; i++) {
            String cat = cats.get(i);
            int w = tabW + (i < rem ? 1 : 0);
            Component label = Component.translatable("gui.tacz_bnb.workbench.cat." + cat);
            categoryTabs.add(new PillRect(cx, 22, w, 16, cat, label, COL_CYAN, resolveCategoryIcon(station, cat)));
            cx += w + gap;
        }

        int fx = 8;
        String[] factions = {"all", "us", "ru", "cn"};
        for (String fac : factions) {
            Component label = Component.translatable("gui.tacz_bnb.workbench.faction." + fac);
            int w = "all".equals(fac) ? 28 : 20;
            factionPills.add(new PillRect(fx, 40, w, 14, fac, label, COL_CYAN, ItemStack.EMPTY));
            fx += w + 2;
        }

        int tx = fx + 8;
        String[] tiers = {"all", "1", "2", "3", "4"};
        int[] tierColors = {COL_CYAN, 0xFF94A3B8, 0xFF4ADE80, 0xFF38BDF8, 0xFFFACC15};
        for (int i = 0; i < tiers.length; i++) {
            String key = tiers[i];
            Component label = "all".equals(key)
                    ? Component.translatable("gui.tacz_bnb.workbench.tier.all")
                    : Component.literal("T" + key);
            int w = "all".equals(key) ? 28 : 22;
            tierPills.add(new PillRect(tx, 40, w, 14, key, label, tierColors[i], ItemStack.EMPTY));
            tx += w + 2;
        }

        // 2. 实景全息模式控件（两行 4+3 分类栏 + 紧凑次栏）
        int holoInnerW = HOLO_W - 16; // 208
        int topRowCount = Math.min(4, count);
        int botRowCount = Math.max(0, count - topRowCount);
        int hx = 8;
        int row1Usable = holoInnerW - 2 * Math.max(0, topRowCount - 1);
        int r1Base = topRowCount > 0 ? row1Usable / topRowCount : holoInnerW;
        int r1Rem = topRowCount > 0 ? row1Usable % topRowCount : 0;
        for (int i = 0; i < topRowCount; i++) {
            String cat = cats.get(i);
            int w = r1Base + (i < r1Rem ? 1 : 0);
            Component label = Component.translatable("gui.tacz_bnb.workbench.cat." + cat);
            holoCategoryTabs.add(new PillRect(hx, 21, w, 14, cat, label, COL_CYAN, resolveCategoryIcon(station, cat)));
            hx += w + 2;
        }
        if (botRowCount > 0) {
            hx = 8;
            int row2Usable = holoInnerW - 2 * Math.max(0, botRowCount - 1);
            int r2Base = row2Usable / botRowCount;
            int r2Rem = row2Usable % botRowCount;
            for (int j = 0; j < botRowCount; j++) {
                String cat = cats.get(topRowCount + j);
                int w = r2Base + (j < r2Rem ? 1 : 0);
                Component label = Component.translatable("gui.tacz_bnb.workbench.cat." + cat);
                holoCategoryTabs.add(new PillRect(hx, 37, w, 14, cat, label, COL_CYAN, resolveCategoryIcon(station, cat)));
                hx += w + 2;
            }
        }

        int hfx = 8;
        for (String fac : factions) {
            String langKey = "all".equals(fac)
                    ? "gui.tacz_bnb.workbench.faction.all_short"
                    : "gui.tacz_bnb.workbench.faction." + fac;
            int w = "all".equals(fac) ? 18 : 16;
            holoFactionPills.add(new PillRect(hfx, 53, w, 14, fac, Component.translatable(langKey), COL_CYAN, ItemStack.EMPTY));
            hfx += w + 1;
        }

        int htx = hfx + 3;
        for (int i = 0; i < tiers.length; i++) {
            String key = tiers[i];
            Component label = "all".equals(key)
                    ? Component.translatable("gui.tacz_bnb.workbench.tier.all_short")
                    : Component.literal("T" + key);
            int w = "all".equals(key) ? 17 : 19;
            holoTierPills.add(new PillRect(htx, 53, w, 14, key, label, tierColors[i], ItemStack.EMPTY));
            htx += w + 1;
        }
    }

    private static ItemStack resolveCategoryIcon(WorkbenchStation station, String cat) {
        if ("all".equals(cat)) {
            return ItemStack.EMPTY;
        }
        if (station == WorkbenchStation.ARMOR) {
            return switch (cat) {
                case "helmets" -> ModItems.OPS_CORE_FAST_MT.get().getDefaultInstance();
                case "helmet_modules" -> ModItems.HELMET_MOD_NVG_GPNVG18.get().getDefaultInstance();
                case "vests" -> ModItems.JPC_2_0.get().getDefaultInstance();
                case "chest_rigs" -> ModItems.RIG_US_SPIRITUS_MK5.get().getDefaultInstance();
                case "plates" -> ModItems.PLATE_NIJ_4_ESAPI.get().getDefaultInstance();
                case "misc" -> ModItems.FLAG_PATCH_TACTICAL.get().getDefaultInstance();
                default -> ItemStack.EMPTY;
            };
        }
        return switch (cat) {
            case "frag_blast" -> safeStack(BlastItems.getItem("grenade_us_m67"));
            case "flash" -> safeStack(BlastItems.getItem("grenade_us_m84"));
            case "smoke" -> safeStack(BlastItems.getItem("grenade_us_m18_green"));
            case "fire_chem" -> safeStack(BlastItems.getItem("grenade_us_an_m14"));
            case "demolition" -> safeStack(BlastItems.getOrdnanceItem("explosive_us_m112_c4"));
            case "tools_crates" -> BlastItems.TOOL_DETONATOR_M57.get().getDefaultInstance();
            default -> ItemStack.EMPTY;
        };
    }

    private static ItemStack safeStack(Item item) {
        return item != null ? item.getDefaultInstance() : ItemStack.EMPTY;
    }

    private void rebuildFilteredList() {
        filteredRecipes.clear();
        Minecraft mc = this.minecraft;
        Player player = mc != null ? mc.player : null;
        String q = lastQuery == null ? "" : lastQuery.trim().toLowerCase(Locale.ROOT);

        for (TacticalWorkbenchRecipe recipe : allStationRecipes) {
            if (!"all".equals(selectedCategory) && !recipe.category().equals(selectedCategory)) {
                continue;
            }
            if (!"all".equals(selectedFaction)) {
                String rf = recipe.faction();
                if (!rf.equals(selectedFaction) && !"neutral".equals(rf)) {
                    continue;
                }
            }
            if (selectedTier > 0 && recipe.tier() != selectedTier) {
                continue;
            }
            if (craftableOnly && player != null && recipe.maxCraftableBatches(player) <= 0) {
                continue;
            }
            if (!q.isEmpty()) {
                ItemStack stack = recipe.resultTemplate();
                String displayName = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
                String path = recipe.getId().getPath().toLowerCase(Locale.ROOT);
                if (!displayName.contains(q) && !path.contains(q)) {
                    continue;
                }
            }
            filteredRecipes.add(recipe);
        }

        int maxScroll = getMaxScrollRow();
        scrollRow = Mth.clamp(scrollRow, 0, maxScroll);
        TacticalWorkbenchRecipe prev = selectedRecipe;
        if (selectedRecipe == null || !filteredRecipes.contains(selectedRecipe)) {
            selectedRecipe = filteredRecipes.isEmpty() ? null : filteredRecipes.get(0);
        }
        if (selectedRecipe != prev) {
            if (this.immersiveMode) {
                this.calloutOverlay.onSelectionChanged();
            }
            pushPreviewState(true);
        }
    }

    private int activeGridCols() {
        return immersiveMode ? HOLO_COLS : COLS;
    }

    private int activeGridRows() {
        return immersiveMode ? HOLO_ROWS : ROWS;
    }

    private int getMaxScrollRow() {
        int cols = activeGridCols();
        int rows = activeGridRows();
        int totalRows = (filteredRecipes.size() + cols - 1) / cols;
        return Math.max(0, totalRows - rows);
    }

    private PillRect getCraftablePillRect() {
        if (immersiveMode) {
            return new PillRect(180, 53, 36, 14, "craftable",
                    Component.translatable("gui.tacz_bnb.workbench.craftable_short"), COL_GREEN, ItemStack.EMPTY);
        }
        return new PillRect(PANEL_W - 64, 40, 56, 14, "craftable",
                Component.translatable("gui.tacz_bnb.workbench.craftable_only"), COL_GREEN, ItemStack.EMPTY);
    }

    private PillRect getModeToggleRect() {
        if (immersiveMode) {
            return new PillRect(192, 3, 24, 14, "mode",
                    Component.translatable("gui.tacz_bnb.workbench.mode_classic_btn"), COL_AMBER, ItemStack.EMPTY);
        }
        return new PillRect(PANEL_W - 34, 3, 26, 14, "mode",
                Component.translatable("gui.tacz_bnb.workbench.mode_immersive_btn"), COL_CYAN, ItemStack.EMPTY);
    }

    private int getCraftBtnX() { return immersiveMode ? (holoX + 10) : (leftPos + RIGHT_X + 2); }
    private int getCraftBtnY() { return immersiveMode ? (holoY + holoH - 22) : (topPos + 205); }
    private int getCraftBtnW() { return immersiveMode ? 136 : 88; }
    private int getCraftBtnH() { return 18; }

    private int getBatchBtnX() { return immersiveMode ? (holoX + 150) : (leftPos + RIGHT_X + 94); }
    private int getBatchBtnY() { return immersiveMode ? (holoY + holoH - 22) : (topPos + 205); }
    private int getBatchBtnW() { return immersiveMode ? 64 : 50; }
    private int getBatchBtnH() { return 18; }

    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        // 自定义全画布与全息绘制标题，不渲染默认原版背包标签
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        if (autoRotate && !draggingPreview && lastFrameMs > 0L) {
            float dt = Math.min(0.05F, (now - lastFrameMs) / 1000.0F);
            float speed = immersiveMode ? 16.0F : 38.0F;
            previewYaw = (previewYaw + dt * speed) % 360.0F;
        }
        lastFrameMs = now;
        if (immersiveMode) {
            WorkbenchCameraController.updateLocalPreview(
                    selectedRecipe != null ? selectedRecipe.resultTemplate() : ItemStack.EMPTY,
                    previewYaw,
                    previewPitch
            );
            renderImmersiveScreen(guiGraphics, mouseX, mouseY, partialTick, now);
            return;
        }

        this.renderBackground(guiGraphics);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        renderForegroundDetails(guiGraphics, mouseX, mouseY, partialTick);
        renderHoveredTooltips(guiGraphics, mouseX, mouseY, mouseX, mouseY);
    }

    private void renderImmersiveScreen(GuiGraphics g, int mouseX, int mouseY, float partialTick, long now) {
        // 电影感柔和边缘暗角 + 左下角极简操作提示（清深度后绝不会遮挡右侧全息面板）
        g.fillGradient(0, 0, this.width, 16, 0x5505080D, 0x0005080D);
        g.fillGradient(0, this.height - 16, this.width, this.height, 0x0005080D, 0x5505080D);
        Component controlsHint = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.workbench.world_controls"));
        int hintW = this.font.width(controlsHint) + 12;
        g.fill(8, this.height - 19, 8 + hintW, this.height - 6, 0x88080D14);
        TacticalUiWidgets.drawOutline(g, 8, this.height - 19, hintW, 13, 0x3338BDF8);
        g.drawString(this.font, controlsHint, 14, this.height - 16, 0xCC94A3B8, false);

        float cnx = Mth.clamp((float) ((mouseX - this.width * 0.5D) / Math.max(1.0F, this.width * 0.5F)), -1.0F, 1.0F);
        float cny = Mth.clamp((float) ((mouseY - this.height * 0.5D) / Math.max(1.0F, this.height * 0.5F)), -1.0F, 1.0F);
        WorkbenchCameraController.setCursorLook(cnx, cny);

        // 先让父类维持虚容器 tick/slot 状态（跳过 background 与 searchBox 绘制）
        super.render(g, mouseX, mouseY, partialTick);

        holoTransform.update(
                this.width, this.height,
                this.holoX, this.holoY, HOLO_W, this.holoH,
                mouseX, mouseY,
                WorkbenchCameraController.getEnterProgress()
        );
        holoTransform.screenToPanel(mouseX, mouseY, this.mappedCursor);
        double panelMouseX = this.mappedCursor[0];
        double panelMouseY = this.mappedCursor[1];
        int rx = (int) Math.floor(panelMouseX - this.holoX);
        int ry = (int) Math.floor(panelMouseY - this.holoY);

        this.hoveredTooltipStack = ItemStack.EMPTY;
        this.hoveredHoloRecipe = null;
        this.hoveredHoloMaterialHint = null;

        holoTransform.begin(g);
        try {
            renderHologramPanelContents(g, panelMouseX, panelMouseY, rx, ry, now);
        } finally {
            holoTransform.end(g);
        }

        this.calloutOverlay.render(
                g, this.font, this.width, this.height, this.holoX,
                this.selectedRecipe, this.hoveredHoloRecipe,
                WorkbenchCameraController.getEnterProgress(), now
        );
        renderImmersiveMiniTags(g, mouseX, mouseY, panelMouseX, panelMouseY);
    }

    private void renderHologramPanelContents(GuiGraphics g, double pmx, double pmy, int rx, int ry, long now) {
        int px = this.holoX;
        int py = this.holoY;

        // 半透明深色战术玻璃底座 + 微扫描线 + 四角准星（严格按 Z 分层杜绝斜面板 Z-fighting）
        g.fill(px, py, px + HOLO_W, py + this.holoH, 0xC8090F17);
        PoseStack pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(0.0F, 0.0F, 0.5F);
            for (int sy = py + 4; sy < py + this.holoH - 4; sy += 4) {
                g.fill(px + 2, sy, px + HOLO_W - 2, sy + 1, 0x0E38BDF8);
            }
            g.fill(px, py + 2, px + 2, py + this.holoH - 2, 0xCC38BDF8);
            TacticalUiWidgets.drawOutline(g, px, py, HOLO_W, this.holoH, 0x7738BDF8);
            TacticalUiWidgets.drawCornerBrackets(g, px, py, HOLO_W, this.holoH, 8, COL_CYAN);
            g.fill(px + 6, py + 19, px + HOLO_W - 6, py + 20, 0x6638BDF8);

            pose.translate(0.0F, 0.0F, 1.5F);

            // 标题 + 计数 + 搜索框 + 模式切换按钮
            Component countComp = TacticalUiWidgets.uiText(filteredRecipes.size() + "/" + allStationRecipes.size());
            int countW = this.font.width(countComp);
            int maxTitleW = Math.max(36, 94 - countW);
            Component titleComp = TacticalUiWidgets.trimUiToWidth(this.font, this.title, maxTitleW);
            g.drawString(this.font, titleComp, px + 8, py + 6, COL_TEXT, false);
            g.drawString(this.font, countComp, px + 100 - countW, py + 6, COL_MUTED, false);

            drawHoloSearchBar(g, px + 104, py + 3, 85, 14, now);

            PillRect modeBtn = getModeToggleRect();
            drawPillButton(g, px + modeBtn.x(), py + modeBtn.y(), modeBtn.w(), modeBtn.h(),
                    modeBtn.label(), ItemStack.EMPTY, false, modeBtn.contains(rx, ry), modeBtn.accentColor(), true);

            // 分类栏（4+3 图标+文字标签）
            for (PillRect tab : holoCategoryTabs) {
                boolean active = selectedCategory.equals(tab.key());
                boolean hovered = tab.contains(rx, ry);
                drawPillButton(g, px + tab.x(), py + tab.y(), tab.w(), tab.h(),
                        tab.label(), tab.icon(), active, hovered, tab.accentColor(), true);
            }

            // 阵营 + T1~T4 + 可造筛选栏
            for (PillRect fac : holoFactionPills) {
                boolean active = selectedFaction.equals(fac.key());
                drawPillButton(g, px + fac.x(), py + fac.y(), fac.w(), fac.h(),
                        fac.label(), ItemStack.EMPTY, active, fac.contains(rx, ry), fac.accentColor(), true);
            }
            for (PillRect tp : holoTierPills) {
                boolean active = ("all".equals(tp.key()) && selectedTier == 0)
                        || (!"all".equals(tp.key()) && Integer.toString(selectedTier).equals(tp.key()));
                drawPillButton(g, px + tp.x(), py + tp.y(), tp.w(), tp.h(),
                        tp.label(), ItemStack.EMPTY, active, tp.contains(rx, ry), tp.accentColor(), true);
            }
            PillRect craftPill = getCraftablePillRect();
            drawPillButton(g, px + craftPill.x(), py + craftPill.y(), craftPill.w(), craftPill.h(),
                    craftPill.label(), ItemStack.EMPTY, craftableOnly, craftPill.contains(rx, ry), COL_GREEN, true);

            // 6×3 网格底座
            g.fill(px + HOLO_GRID_X - 2, py + HOLO_GRID_Y - 2,
                    px + HOLO_SCROLLBAR_X + HOLO_SCROLLBAR_W + 2, py + HOLO_GRID_Y + HOLO_GRID_H + 2, 0x99070B10);
            pose.pushPose();
            pose.translate(0.0F, 0.0F, 0.4F);
            TacticalUiWidgets.drawOutline(g, px + HOLO_GRID_X - 2, py + HOLO_GRID_Y - 2,
                    HOLO_SCROLLBAR_X + HOLO_SCROLLBAR_W - HOLO_GRID_X + 4, HOLO_GRID_H + 4, 0x4438BDF8);
            pose.popPose();

            Minecraft mc = this.minecraft;
            Player player = mc != null ? mc.player : null;
            int startIdx = scrollRow * HOLO_COLS;
            for (int row = 0; row < HOLO_ROWS; row++) {
                for (int col = 0; col < HOLO_COLS; col++) {
                    int idx = startIdx + row * HOLO_COLS + col;
                    int cx = px + HOLO_GRID_X + col * (HOLO_CELL + HOLO_GAP);
                    int cy = py + HOLO_GRID_Y + row * (HOLO_CELL + HOLO_GAP);
                    boolean hovered = rx >= (cx - px) && rx < (cx - px + HOLO_CELL)
                            && ry >= (cy - py) && ry < (cy - py + HOLO_CELL);

                    if (idx >= filteredRecipes.size()) {
                        pose.pushPose();
                        pose.translate(0.0F, 0.0F, 0.3F);
                        g.fill(cx, cy, cx + HOLO_CELL, cy + HOLO_CELL, 0x440D121A);
                        pose.popPose();
                        continue;
                    }

                    TacticalWorkbenchRecipe recipe = filteredRecipes.get(idx);
                    boolean isSelected = recipe == selectedRecipe;
                    int bg = isSelected ? COL_BG_CARD_SEL : (hovered ? COL_BG_CARD_HOVER : 0xCC111722);
                    pose.pushPose();
                    pose.translate(0.0F, 0.0F, 0.4F);
                    g.fill(cx, cy, cx + HOLO_CELL, cy + HOLO_CELL, bg);
                    pose.translate(0.0F, 0.0F, 0.5F);
                    TacticalUiWidgets.drawOutline(g, cx, cy, HOLO_CELL, HOLO_CELL,
                            isSelected ? COL_CYAN : (hovered ? 0xAA38BDF8 : 0xFF1F2A38));

                    int tierColor = getTierColor(recipe.tier());
                    g.fill(cx + 1, cy + HOLO_CELL - 2, cx + HOLO_CELL - 1, cy + HOLO_CELL - 1, tierColor);

                    int maxBatches = player != null ? recipe.maxCraftableBatches(player) : 0;
                    if (maxBatches > 0) {
                        int dotCol = (player != null && player.isCreative()) ? COL_CYAN : COL_GREEN;
                        g.fill(cx + HOLO_CELL - 5, cy + 2, cx + HOLO_CELL - 2, cy + 5, dotCol);
                    }
                    pose.popPose();

                    ItemStack stack = recipe.resultTemplate();
                    HologramPanelTransform.renderPanelItem(g, stack, cx + 7.5F, cy + 6.5F, 1.0F);

                    if (stack.getCount() > 1) {
                        Component badge = TacticalUiWidgets.uiText("×" + stack.getCount());
                        pose.pushPose();
                        pose.translate(0.0F, 0.0F, 28.0F);
                        g.drawString(this.font, badge, cx + HOLO_CELL - this.font.width(badge) - 2, cy + HOLO_CELL - 11, COL_TEXT, true);
                        pose.popPose();
                    }
                    if (hovered) {
                        this.hoveredHoloRecipe = recipe;
                    }
                }
            }

            // 滚动条
            int sbX = px + HOLO_SCROLLBAR_X;
            int sbY = py + HOLO_GRID_Y;
            g.fill(sbX, sbY, sbX + HOLO_SCROLLBAR_W, sbY + HOLO_GRID_H, 0xFF0A0E14);
            pose.pushPose();
            pose.translate(0.0F, 0.0F, 0.5F);
            int maxScroll = getMaxScrollRow();
            if (maxScroll > 0) {
                int totalRows = (filteredRecipes.size() + HOLO_COLS - 1) / HOLO_COLS;
                int thumbH = Math.max(14, (int) ((HOLO_ROWS / (float) totalRows) * HOLO_GRID_H));
                int thumbY = sbY + (int) ((scrollRow / (float) maxScroll) * (HOLO_GRID_H - thumbH));
                g.fill(sbX + 1, thumbY, sbX + HOLO_SCROLLBAR_W - 1, thumbY + thumbH, COL_CYAN);
            } else {
                g.fill(sbX + 1, sbY + 2, sbX + HOLO_SCROLLBAR_W - 1, sbY + HOLO_GRID_H - 2, 0x3338BDF8);
            }
            pose.popPose();

            // 详情区（物品名称 + T级/阵营 + 双列材料清单）
            int detailY = py + HOLO_GRID_Y + HOLO_GRID_H + 3;
            g.fill(px + 8, detailY, px + HOLO_W - 8, detailY + 1, 0x4438BDF8);
            if (selectedRecipe == null) {
                Component empty = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.workbench.empty"));
                g.drawString(this.font, empty, px + 14, detailY + 14, COL_MUTED, false);
                return;
            }

            String tagStr = "T" + selectedRecipe.tier()
                    + ("neutral".equals(selectedRecipe.faction()) ? "" : "·" + selectedRecipe.faction().toUpperCase(Locale.ROOT));
            Component tagComp = TacticalUiWidgets.uiText(tagStr);
            int tagW = this.font.width(tagComp);
            int outCount = selectedRecipe.resultTemplate().getCount();
            Component outComp = outCount > 1 ? TacticalUiWidgets.uiText("×" + outCount) : Component.empty();
            int outW = outCount > 1 ? this.font.width(outComp) + 4 : 0;
            int nameMaxW = HOLO_W - 22 - tagW - outW;

            Component itemName = TacticalUiWidgets.trimUiToWidth(this.font, selectedRecipe.resultTemplate().getHoverName().getString(), nameMaxW);
            g.drawString(this.font, itemName, px + 10, detailY + 3, COL_TEXT, false);
            int rightCursor = px + HOLO_W - 10;
            if (outCount > 1) {
                rightCursor -= this.font.width(outComp);
                g.drawString(this.font, outComp, rightCursor, detailY + 3, COL_AMBER, false);
                rightCursor -= 4;
            }
            g.drawString(this.font, tagComp, rightCursor - tagW, detailY + 3, getTierColor(selectedRecipe.tier()), false);

            int matStartY = detailY + 13;
            g.fill(px + 8, matStartY - 1, px + HOLO_W - 8, matStartY, 0x2238BDF8);

            List<TacticalWorkbenchRecipe.MaterialCost> mats = selectedRecipe.materials();
            int matRows = (mats.size() + 1) / 2;
            int rowStep = matRows <= 2 ? 11 : 9;
            Inventory inv = player != null ? player.getInventory() : null;
            boolean creative = player != null && player.isCreative();
            int cycleIdx = (int) ((now / 1100L) & 0x7FFF);
            int btnY = getCraftBtnY();

            for (int i = 0; i < mats.size(); i++) {
                int col = i % 2;
                int row = i / 2;
                int mry = matStartY + 1 + row * rowStep;
                if (mry + 8 > btnY - 2) {
                    break;
                }
                int colX = px + 10 + col * 103;
                int colW = 99;

                TacticalWorkbenchRecipe.MaterialCost cost = mats.get(i);
                ItemStack[] choices = cost.ingredient().getItems();
                ItemStack displayMat = choices.length > 0 ? choices[cycleIdx % choices.length] : ItemStack.EMPTY;
                if (!displayMat.isEmpty()) {
                    HologramPanelTransform.renderPanelItem(g, displayMat, colX, mry, 0.5625F);
                }

                int have = (inv != null) ? TacticalWorkbenchRecipe.countAvailable(inv, cost.ingredient()) : 0;
                boolean ok = creative || have >= cost.count();
                Component qtyComp = TacticalUiWidgets.uiText(creative ? ("∞/" + cost.count()) : (have + "/" + cost.count()));
                int qtyW = this.font.width(qtyComp);

                if (!displayMat.isEmpty() && pmx >= colX && pmx < colX + colW && pmy >= mry && pmy < mry + rowStep) {
                    this.hoveredHoloMaterialHint = Component.literal(displayMat.getHoverName().getString() + " · " + qtyComp.getString());
                    this.hoveredHoloMaterialAccent = ok ? COL_GREEN : COL_RED;
                }

                String matName = displayMat.isEmpty() ? "?" : displayMat.getHoverName().getString();
                Component trimmedMat = TacticalUiWidgets.trimUiToWidth(this.font, matName, Math.max(24, colW - 13 - qtyW));
                pose.pushPose();
                pose.translate(0.0F, 0.0F, 0.8F);
                g.drawString(this.font, trimmedMat, colX + 11, mry + 1, COL_TEXT, false);
                g.drawString(this.font, qtyComp, colX + colW - qtyW, mry + 1, ok ? COL_GREEN : COL_RED, false);
                pose.popPose();
            }

            // 制造按钮
            int maxBatches = player != null ? selectedRecipe.maxCraftableBatches(player) : 0;
            boolean canCraft1 = maxBatches >= 1;
            boolean canBatch = creative || maxBatches >= 2;
            int batchRuns = creative ? 4 : Math.min(4, Math.max(2, maxBatches));
            int totalBatchItems = batchRuns * Math.max(1, selectedRecipe.resultTemplate().getCount());

            drawActionButton(g, getCraftBtnX(), getCraftBtnY(), getCraftBtnW(), getCraftBtnH(),
                    Component.translatable("gui.tacz_bnb.workbench.btn_craft"),
                    canCraft1, isOverCraftBtn(pmx, pmy));
            drawActionButton(g, getBatchBtnX(), getBatchBtnY(), getBatchBtnW(), getBatchBtnH(),
                    Component.translatable("gui.tacz_bnb.workbench.btn_batch", totalBatchItems),
                    canBatch, canBatch && isOverBatchBtn(pmx, pmy));

            if (feedbackMsg != null && now < feedbackExpireMs) {
                Component fbComp = TacticalUiWidgets.uiText(feedbackMsg);
                int fbW = this.font.width(fbComp);
                int fx = px + (HOLO_W - fbW) / 2;
                int fy = btnY - 12;
                pose.pushPose();
                pose.translate(0.0F, 0.0F, 28.0F);
                g.fill(fx - 4, fy - 2, fx + fbW + 4, fy + 10, 0xEE091018);
                pose.translate(0.0F, 0.0F, 0.6F);
                TacticalUiWidgets.drawOutline(g, fx - 4, fy - 2, fbW + 8, 12, feedbackColor);
                g.drawString(this.font, fbComp, fx, fy, feedbackColor, false);
                pose.popPose();
            }
        } finally {
            pose.popPose();
        }
    }

    private void drawHoloSearchBar(GuiGraphics g, int x, int y, int w, int h, long now) {
        boolean focused = this.searchBox != null && this.searchBox.isFocused();
        g.fill(x, y, x + w, y + h, 0xDD080D14);
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, 0.8F);
        TacticalUiWidgets.drawOutline(g, x, y, w, h, focused ? COL_CYAN : 0xFF283A4E);

        String val = this.searchBox != null ? this.searchBox.getValue() : "";
        int innerW = w - 8;
        if (val.isEmpty() && !focused) {
            Component hint = TacticalUiWidgets.trimUiToWidth(this.font,
                    Component.translatable("gui.tacz_bnb.workbench.search_hint").getString(), innerW);
            g.drawString(this.font, hint, x + 4, y + (h - 8) / 2, 0xFF64748B, false);
            pose.popPose();
            return;
        }
        String visible = val;
        while (!visible.isEmpty() && this.font.width(TacticalUiWidgets.uiText(visible)) > innerW) {
            visible = visible.substring(1);
        }
        Component shown = TacticalUiWidgets.uiText(visible);
        g.drawString(this.font, shown, x + 4, y + (h - 8) / 2, COL_TEXT, false);
        if (focused && ((now / 500L) & 1L) == 0L) {
            int cx = Math.min(x + w - 4, x + 4 + this.font.width(shown));
            g.fill(cx, y + 3, cx + 1, y + h - 3, COL_CYAN);
        }
        pose.popPose();
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        if (immersiveMode) {
            return;
        }
        int x = this.leftPos;
        int y = this.topPos;
        TacticalUiWidgets.drawTerminalFrame(g, x, y, PANEL_W, PANEL_H);

        // 标题、副标计数、自定义搜索框与「实景」模式切换按钮
        g.drawString(this.font, TacticalUiWidgets.uiText(this.title), x + 8, y + 6, COL_TEXT, false);
        Component countText = TacticalUiWidgets.uiText(filteredRecipes.size() + " / " + allStationRecipes.size());
        g.drawString(this.font, countText, x + PANEL_W - 160 - this.font.width(countText), y + 6, COL_MUTED, false);

        int sbX = x + PANEL_W - 154;
        int sbY = y + 3;
        boolean searchFocused = this.searchBox != null && this.searchBox.isFocused();
        g.fill(sbX, sbY, sbX + 116, sbY + 14, 0xFF0A0E14);
        TacticalUiWidgets.drawOutline(g, sbX, sbY, 116, 14, searchFocused ? COL_CYAN : 0xFF233042);

        PillRect modeBtn = getModeToggleRect();
        drawPillButton(g, x + modeBtn.x(), y + modeBtn.y(), modeBtn.w(), modeBtn.h(),
                modeBtn.label(), ItemStack.EMPTY, false, modeBtn.contains(mouseX - x, mouseY - y), modeBtn.accentColor(), false);

        // 分类标签栏（带代表微缩图标）
        for (PillRect tab : categoryTabs) {
            boolean active = selectedCategory.equals(tab.key());
            boolean hovered = tab.contains(mouseX - x, mouseY - y);
            drawPillButton(g, x + tab.x(), y + tab.y(), tab.w(), tab.h(), tab.label(), tab.icon(), active, hovered, tab.accentColor(), false);
        }

        // 阵营与 Tier 筛选栏 + 仅看可造开关
        for (PillRect fac : factionPills) {
            boolean active = selectedFaction.equals(fac.key());
            boolean hovered = fac.contains(mouseX - x, mouseY - y);
            drawPillButton(g, x + fac.x(), y + fac.y(), fac.w(), fac.h(), fac.label(), ItemStack.EMPTY, active, hovered, fac.accentColor(), false);
        }
        for (PillRect tp : tierPills) {
            boolean active = ("all".equals(tp.key()) && selectedTier == 0)
                    || (!"all".equals(tp.key()) && Integer.toString(selectedTier).equals(tp.key()));
            boolean hovered = tp.contains(mouseX - x, mouseY - y);
            drawPillButton(g, x + tp.x(), y + tp.y(), tp.w(), tp.h(), tp.label(), ItemStack.EMPTY, active, hovered, tp.accentColor(), false);
        }
        PillRect craftPill = getCraftablePillRect();
        drawPillButton(
                g, x + craftPill.x(), y + craftPill.y(), craftPill.w(), craftPill.h(),
                craftPill.label(), ItemStack.EMPTY, craftableOnly, craftPill.contains(mouseX - x, mouseY - y), COL_GREEN, false
        );

        // 左侧网格底板与右侧检视底板
        g.fill(x + GRID_X - 2, y + GRID_Y - 2, x + SCROLLBAR_X + SCROLLBAR_W + 2, y + GRID_Y + GRID_H + 2, 0xFF0B0F15);
        TacticalUiWidgets.drawOutline(g, x + GRID_X - 2, y + GRID_Y - 2,
                SCROLLBAR_X + SCROLLBAR_W - GRID_X + 4, GRID_H + 4, 0x4438BDF8);

        g.fill(x + RIGHT_X, y + GRID_Y - 2, x + PANEL_W - 6, y + PANEL_H - 6, 0xFF0E141D);
        TacticalUiWidgets.drawOutline(g, x + RIGHT_X, y + GRID_Y - 2, PANEL_W - 6 - RIGHT_X, PANEL_H - 6 - (GRID_Y - 2), 0x4438BDF8);
        TacticalUiWidgets.drawBlueprintStage(g, x + STAGE_X, y + STAGE_Y, STAGE_W, STAGE_H, 7);
    }

    private void renderForegroundDetails(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = this.leftPos;
        int y = this.topPos;
        Minecraft mc = this.minecraft;
        Player player = mc != null ? mc.player : null;
        hoveredTooltipStack = ItemStack.EMPTY;

        // 1. 左侧 6x5 配方格子
        int startIdx = scrollRow * COLS;
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                int idx = startIdx + row * COLS + col;
                int cx = x + GRID_X + col * (CELL + GAP);
                int cy = y + GRID_Y + row * (CELL + GAP);
                boolean hovered = mouseX >= cx && mouseX < cx + CELL && mouseY >= cy && mouseY < cy + CELL;

                if (idx >= filteredRecipes.size()) {
                    g.fill(cx, cy, cx + CELL, cy + CELL, 0x440D121A);
                    continue;
                }

                TacticalWorkbenchRecipe recipe = filteredRecipes.get(idx);
                boolean isSelected = recipe == selectedRecipe;
                int bg = isSelected ? COL_BG_CARD_SEL : (hovered ? COL_BG_CARD_HOVER : COL_BG_CARD);
                g.fill(cx, cy, cx + CELL, cy + CELL, bg);
                TacticalUiWidgets.drawOutline(g, cx, cy, CELL, CELL,
                        isSelected ? COL_CYAN : (hovered ? 0x9938BDF8 : 0xFF1F2A38));

                int tierColor = getTierColor(recipe.tier());
                g.fill(cx + 1, cy + CELL - 2, cx + CELL - 1, cy + CELL - 1, tierColor);

                ItemStack stack = recipe.resultTemplate();
                g.renderItem(stack, cx + 7, cy + 6);

                if (stack.getCount() > 1) {
                    Component badge = TacticalUiWidgets.uiText("×" + stack.getCount());
                    g.pose().pushPose();
                    g.pose().translate(0.0F, 0.0F, 220.0F);
                    g.drawString(this.font, badge, cx + CELL - this.font.width(badge) - 2, cy + CELL - 11, COL_TEXT, true);
                    g.pose().popPose();
                }

                int maxBatches = player != null ? recipe.maxCraftableBatches(player) : 0;
                if (maxBatches > 0) {
                    int dotCol = (player != null && player.isCreative()) ? COL_CYAN : COL_GREEN;
                    g.fill(cx + CELL - 5, cy + 2, cx + CELL - 2, cy + 5, dotCol);
                }

                if (hovered) {
                    hoveredTooltipStack = stack;
                }
            }
        }

        // 2. 滚动条
        int sbX = x + SCROLLBAR_X;
        int sbY = y + GRID_Y;
        g.fill(sbX, sbY, sbX + SCROLLBAR_W, sbY + GRID_H, 0xFF0A0E14);
        int maxScroll = getMaxScrollRow();
        if (maxScroll > 0) {
            int totalRows = (filteredRecipes.size() + COLS - 1) / COLS;
            int thumbH = Math.max(16, (int) ((ROWS / (float) totalRows) * GRID_H));
            int thumbY = sbY + (int) ((scrollRow / (float) maxScroll) * (GRID_H - thumbH));
            g.fill(sbX + 1, thumbY, sbX + SCROLLBAR_W - 1, thumbY + thumbH, COL_CYAN);
        } else {
            g.fill(sbX + 1, sbY + 2, sbX + SCROLLBAR_W - 1, sbY + GRID_H - 2, 0x3338BDF8);
        }

        // 3. 右侧详情与 3D 预览
        if (selectedRecipe == null) {
            Component empty = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.workbench.empty"));
            g.drawString(this.font, empty, x + RIGHT_X + 12, y + STAGE_Y + 26, COL_MUTED, false);
            return;
        }

        renderSelected3DPreview(g, x + STAGE_X, y + STAGE_Y, selectedRecipe.resultTemplate());

        int tCol = getTierColor(selectedRecipe.tier());
        String tagStr = "T" + selectedRecipe.tier() + ("neutral".equals(selectedRecipe.faction()) ? "" : " · " + selectedRecipe.faction().toUpperCase(Locale.ROOT));
        g.drawString(this.font, TacticalUiWidgets.uiText(tagStr), x + STAGE_X + 5, y + STAGE_Y + 4, tCol, false);
        if (selectedRecipe.resultTemplate().getCount() > 1) {
            Component outBadge = TacticalUiWidgets.uiText("×" + selectedRecipe.resultTemplate().getCount());
            g.drawString(this.font, outBadge, x + STAGE_X + STAGE_W - this.font.width(outBadge) - 5, y + STAGE_Y + 4, COL_AMBER, false);
        }

        int nameY = y + STAGE_Y + STAGE_H + 4;
        Component itemName = TacticalUiWidgets.trimUiToWidth(this.font, selectedRecipe.resultTemplate().getHoverName().getString(), STAGE_W - 4);
        g.drawString(this.font, itemName, x + RIGHT_X + 5, nameY, COL_TEXT, false);

        int reqHeaderY = nameY + 11;
        g.fill(x + RIGHT_X + 4, reqHeaderY, x + PANEL_W - 10, reqHeaderY + 1, 0x3338BDF8);
        g.drawString(this.font, TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.workbench.materials")), x + RIGHT_X + 5, reqHeaderY + 3, COL_MUTED, false);

        List<TacticalWorkbenchRecipe.MaterialCost> mats = selectedRecipe.materials();
        int rowStep = mats.size() > 4 ? 11 : 12;
        int listY = reqHeaderY + 14;
        Inventory inv = player != null ? player.getInventory() : null;
        boolean creative = player != null && player.isCreative();
        long now = Util.getMillis();
        int cycleIdx = (int) ((now / 1100L) & 0x7FFF);

        for (int i = 0; i < mats.size(); i++) {
            TacticalWorkbenchRecipe.MaterialCost cost = mats.get(i);
            int ry = listY + i * rowStep;
            if (ry + 10 > getCraftBtnY() - 2) {
                break;
            }
            ItemStack[] choices = cost.ingredient().getItems();
            ItemStack displayMat = choices.length > 0 ? choices[cycleIdx % choices.length] : ItemStack.EMPTY;
            if (!displayMat.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(x + RIGHT_X + 5, ry, 0.0F);
                g.pose().scale(0.625F, 0.625F, 1.0F);
                g.renderItem(displayMat, 0, 0);
                g.pose().popPose();
            }

            int have = (inv != null) ? TacticalWorkbenchRecipe.countAvailable(inv, cost.ingredient()) : 0;
            boolean ok = creative || have >= cost.count();
            Component qtyComp = TacticalUiWidgets.uiText(creative ? ("∞/" + cost.count()) : (have + "/" + cost.count()));
            int qtyW = this.font.width(qtyComp);

            String matName = displayMat.isEmpty() ? "?" : displayMat.getHoverName().getString();
            int maxNamePx = STAGE_W - 22 - qtyW;
            Component trimmedMat = TacticalUiWidgets.trimUiToWidth(this.font, matName, maxNamePx);

            g.drawString(this.font, trimmedMat, x + RIGHT_X + 18, ry + 1, COL_TEXT, false);
            g.drawString(this.font, qtyComp, x + PANEL_W - 10 - qtyW, ry + 1, ok ? COL_GREEN : COL_RED, false);
        }

        if (feedbackMsg != null && now < feedbackExpireMs) {
            Component fbComp = TacticalUiWidgets.uiText(feedbackMsg);
            int fbW = this.font.width(fbComp);
            g.drawString(this.font, fbComp, x + RIGHT_X + (STAGE_W - fbW) / 2, getCraftBtnY() - 10, feedbackColor, false);
        }

        int maxBatches = player != null ? selectedRecipe.maxCraftableBatches(player) : 0;
        boolean canCraft1 = maxBatches >= 1;
        boolean canBatch = creative || maxBatches >= 2;
        int batchRuns = creative ? 4 : Math.min(4, Math.max(2, maxBatches));
        int totalBatchItems = batchRuns * Math.max(1, selectedRecipe.resultTemplate().getCount());

        drawActionButton(
                g, getCraftBtnX(), getCraftBtnY(), getCraftBtnW(), getCraftBtnH(),
                Component.translatable("gui.tacz_bnb.workbench.btn_craft"),
                canCraft1,
                isOverCraftBtn(mouseX, mouseY)
        );
        drawActionButton(
                g, getBatchBtnX(), getBatchBtnY(), getBatchBtnW(), getBatchBtnH(),
                Component.translatable("gui.tacz_bnb.workbench.btn_batch", totalBatchItems),
                canBatch,
                canBatch && isOverBatchBtn(mouseX, mouseY)
        );
    }

    private void renderSelected3DPreview(GuiGraphics guiGraphics, int stageX, int stageY, ItemStack stack) {
        PoseStack poseStack = guiGraphics.pose();
        float cx = stageX + STAGE_W / 2.0F;
        float cy = stageY + STAGE_H / 2.0F + 2.0F;
        guiGraphics.enableScissor(stageX + 1, stageY + 1, stageX + STAGE_W - 1, stageY + STAGE_H - 1);
        try {
            Lighting.setupForEntityInInventory();
            RenderSystem.enableDepthTest();
            poseStack.pushPose();
            try {
                poseStack.translate(cx, cy, 120.0F);
                poseStack.scale(42.0F, -42.0F, -42.0F);
                MultiBufferSource.BufferSource bufferSource = Minecraft.getInstance().renderBuffers().bufferSource();
                boolean rendered = TacticalGeoItemRenderer.renderCustomPreview(
                        stack, poseStack, bufferSource, previewYaw, previewPitch
                );
                bufferSource.endBatch();
                if (!rendered) {
                    Lighting.setupFor3DItems();
                    poseStack.popPose();
                    poseStack.pushPose();
                    poseStack.translate(cx - 16.0F, cy - 16.0F, 120.0F);
                    poseStack.scale(2.0F, 2.0F, 2.0F);
                    guiGraphics.renderItem(stack, 0, 0);
                }
            } finally {
                poseStack.popPose();
            }
        } finally {
            RenderSystem.disableDepthTest();
            Lighting.setupFor3DItems();
            guiGraphics.disableScissor();
        }
    }

    private void renderImmersiveMiniTags(GuiGraphics g, int screenMouseX, int screenMouseY, double hitMouseX, double hitMouseY) {
        if (this.hoveredHoloMaterialHint != null) {
            WorkbenchCalloutOverlay.renderCompactTag(
                    g, this.font, this.hoveredHoloMaterialHint,
                    screenMouseX, screenMouseY, this.width, this.height, this.hoveredHoloMaterialAccent
            );
            return;
        }
        PillRect modeBtn = getModeToggleRect();
        if (modeBtn.contains(hitMouseX - this.holoX, hitMouseY - this.holoY)) {
            WorkbenchCalloutOverlay.renderCompactTag(
                    g, this.font, Component.translatable("gui.tacz_bnb.workbench.mode_classic_hint"),
                    screenMouseX, screenMouseY, this.width, this.height, COL_AMBER
            );
            return;
        }
        if (isOverCraftBtn(hitMouseX, hitMouseY) && selectedRecipe != null) {
            WorkbenchCalloutOverlay.renderCompactTag(
                    g, this.font, Component.translatable("gui.tacz_bnb.workbench.craft_shift_hint"),
                    screenMouseX, screenMouseY, this.width, this.height, COL_GREEN
            );
            return;
        }
        if (isOverBatchBtn(hitMouseX, hitMouseY) && selectedRecipe != null) {
            Player player = this.minecraft != null ? this.minecraft.player : null;
            int max = player != null ? selectedRecipe.maxCraftableBatches(player) : 0;
            int runs = (player != null && player.isCreative()) ? 4 : Math.min(4, Math.max(2, max));
            int totalItems = runs * Math.max(1, selectedRecipe.resultTemplate().getCount());
            WorkbenchCalloutOverlay.renderCompactTag(
                    g, this.font, Component.translatable("gui.tacz_bnb.workbench.batch_hint", runs, totalItems),
                    screenMouseX, screenMouseY, this.width, this.height, COL_GREEN
            );
        }
    }

    private void renderHoveredTooltips(GuiGraphics g, int screenMouseX, int screenMouseY, double hitMouseX, double hitMouseY) {
        if (!hoveredTooltipStack.isEmpty()) {
            g.renderTooltip(this.font, hoveredTooltipStack, screenMouseX, screenMouseY);
            return;
        }
        int baseX = immersiveMode ? this.holoX : this.leftPos;
        int baseY = immersiveMode ? this.holoY : this.topPos;
        PillRect modeBtn = getModeToggleRect();
        if (modeBtn.contains(hitMouseX - baseX, hitMouseY - baseY)) {
            String hintKey = immersiveMode
                    ? "gui.tacz_bnb.workbench.mode_classic_hint"
                    : "gui.tacz_bnb.workbench.mode_immersive_hint";
            g.renderTooltip(this.font,
                    List.of(TacticalUiWidgets.uiText(Component.translatable(hintKey)).withStyle(ChatFormatting.GRAY)),
                    Optional.empty(), screenMouseX, screenMouseY);
            return;
        }
        if (!immersiveMode) {
            int rx = (int) (hitMouseX - this.leftPos);
            int ry = (int) (hitMouseY - this.topPos);
            if (rx >= STAGE_X && rx < STAGE_X + STAGE_W && ry >= STAGE_Y && ry < STAGE_Y + STAGE_H && selectedRecipe != null) {
                g.renderTooltip(this.font,
                        List.of(TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.workbench.preview_hint")).withStyle(ChatFormatting.GRAY)),
                        Optional.empty(), screenMouseX, screenMouseY);
                return;
            }
        }
        if (isOverCraftBtn(hitMouseX, hitMouseY) && selectedRecipe != null) {
            g.renderTooltip(this.font,
                    List.of(TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.workbench.craft_shift_hint")).withStyle(ChatFormatting.GRAY)),
                    Optional.empty(), screenMouseX, screenMouseY);
            return;
        }
        if (isOverBatchBtn(hitMouseX, hitMouseY) && selectedRecipe != null) {
            Player player = this.minecraft != null ? this.minecraft.player : null;
            int max = player != null ? selectedRecipe.maxCraftableBatches(player) : 0;
            int runs = (player != null && player.isCreative()) ? 4 : Math.min(4, Math.max(2, max));
            int totalItems = runs * Math.max(1, selectedRecipe.resultTemplate().getCount());
            g.renderTooltip(this.font,
                    List.of(TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.workbench.batch_hint", runs, totalItems)).withStyle(ChatFormatting.GRAY)),
                    Optional.empty(), screenMouseX, screenMouseY);
        }
    }

    private void drawPillButton(GuiGraphics g, int x, int y, int w, int h, Component text, ItemStack icon,
                                boolean active, boolean hovered, int accentColor, boolean inPanelTransform) {
        int bg = active ? 0xCC1A2D40 : (hovered ? 0xCC16202C : (inPanelTransform ? 0xBB0D131B : 0xFF0E141C));
        int border = active ? accentColor : (hovered ? 0x8838BDF8 : 0xFF233042);
        int textCol = active ? accentColor : (hovered ? COL_TEXT : COL_MUTED);
        g.fill(x, y, x + w, y + h, bg);
        PoseStack pose = g.pose();
        pose.pushPose();
        if (inPanelTransform) {
            pose.translate(0.0F, 0.0F, 0.8F);
        }
        TacticalUiWidgets.drawOutline(g, x, y, w, h, border);
        if (icon != null && !icon.isEmpty()) {
            Component label = TacticalUiWidgets.trimUiToWidth(this.font, text, w - 16);
            int tw = this.font.width(label);
            int contentW = 10 + 2 + tw;
            int startX = x + Math.max(2, (w - contentW) / 2);
            if (inPanelTransform) {
                HologramPanelTransform.renderPanelItem(g, icon, startX, y + (h - 10) / 2.0F, 0.625F);
            } else {
                pose.pushPose();
                pose.translate(startX, y + (h - 10) / 2.0F, 0.0F);
                pose.scale(0.625F, 0.625F, 1.0F);
                g.renderItem(icon, 0, 0);
                pose.popPose();
            }
            g.drawString(this.font, label, startX + 12, y + (h - 8) / 2, textCol, false);
        } else {
            Component label = TacticalUiWidgets.trimUiToWidth(this.font, text, w - 4);
            int tw = this.font.width(label);
            g.drawString(this.font, label, x + (w - tw) / 2, y + (h - 8) / 2, textCol, false);
        }
        pose.popPose();
    }

    private void drawActionButton(GuiGraphics g, int x, int y, int w, int h, Component text,
                                  boolean enabled, boolean hovered) {
        int bg = !enabled ? 0xDD151920 : (hovered ? 0xEE1F4D36 : 0xDD153726);
        int border = !enabled ? 0xFF28303D : (hovered ? COL_GREEN : 0xAA22C55E);
        int textCol = !enabled ? 0xFF5A6578 : COL_TEXT;
        g.fill(x, y, x + w, y + h, bg);
        PoseStack pose = g.pose();
        pose.pushPose();
        if (immersiveMode) {
            pose.translate(0.0F, 0.0F, 0.8F);
        }
        TacticalUiWidgets.drawOutline(g, x, y, w, h, border);
        Component styled = TacticalUiWidgets.uiText(text);
        int tw = this.font.width(styled);
        g.drawString(this.font, styled, x + (w - tw) / 2, y + (h - 8) / 2, textCol, false);
        pose.popPose();
    }

    static int getTierColor(int tier) {
        return switch (tier) {
            case 2 -> 0xFF4ADE80;
            case 3 -> 0xFF38BDF8;
            case 4 -> 0xFFFACC15;
            default -> 0xFF94A3B8;
        };
    }

    private boolean isOverCraftBtn(double mx, double my) {
        int bx = getCraftBtnX();
        int by = getCraftBtnY();
        return mx >= bx && mx < bx + getCraftBtnW() && my >= by && my < by + getCraftBtnH();
    }

    private boolean isOverBatchBtn(double mx, double my) {
        int bx = getBatchBtnX();
        int by = getBatchBtnY();
        return mx >= bx && mx < bx + getBatchBtnW() && my >= by && my < by + getBatchBtnH();
    }

    private void playClickSound() {
        if (this.minecraft != null) {
            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    private void triggerCraft(int requestedBatches) {
        if (selectedRecipe == null || this.minecraft == null || this.minecraft.player == null) {
            return;
        }
        Player player = this.minecraft.player;
        int max = selectedRecipe.maxCraftableBatches(player);
        int actual = player.isCreative() ? requestedBatches : Math.min(requestedBatches, max);
        if (actual <= 0) {
            applyServerFeedback(0, false);
            return;
        }
        playClickSound();
        BastionNetwork.sendWorkbenchCraft(this.menu.containerId, selectedRecipe.getId(), actual);
    }

    private boolean isInsideHoloPanel(double rx, double ry) {
        return rx >= 0 && rx < HOLO_W && ry >= 0 && ry < this.holoH;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.immersiveMode) {
            holoTransform.screenToPanel(mouseX, mouseY, this.mappedCursor);
            double pmx = this.mappedCursor[0];
            double pmy = this.mappedCursor[1];
            double rx = pmx - this.holoX;
            double ry = pmy - this.holoY;

            // 点击在斜面板外（左侧实景区域）直接触发台面 3D 物品旋转控制
            if (!isInsideHoloPanel(rx, ry)) {
                if (this.searchBox != null) {
                    this.searchBox.setFocused(false);
                    if (this.getFocused() == this.searchBox) {
                        this.setFocused(null);
                    }
                }
                if (button == 0) {
                    this.draggingPreview = true;
                    this.autoRotate = false;
                    return true;
                }
                return super.mouseClicked(mouseX, mouseY, button);
            }

            if (this.searchBox != null && rx >= 104 && rx < 189 && ry >= 3 && ry < 17) {
                if (button == 1) {
                    this.searchBox.setValue("");
                }
                this.searchBox.setFocused(true);
                this.setFocused(this.searchBox);
                return true;
            }
            if (this.searchBox != null) {
                this.searchBox.setFocused(false);
                if (this.getFocused() == this.searchBox) {
                    this.setFocused(null);
                }
            }

            if (button != 0) {
                return true;
            }

            PillRect modeBtn = getModeToggleRect();
            if (modeBtn.contains(rx, ry)) {
                toggleWorkbenchMode();
                return true;
            }
            for (PillRect tab : holoCategoryTabs) {
                if (tab.contains(rx, ry)) {
                    if (!selectedCategory.equals(tab.key())) {
                        selectedCategory = tab.key();
                        scrollRow = 0;
                        rebuildFilteredList();
                        playClickSound();
                    }
                    return true;
                }
            }
            for (PillRect fac : holoFactionPills) {
                if (fac.contains(rx, ry)) {
                    if (!selectedFaction.equals(fac.key())) {
                        selectedFaction = fac.key();
                        scrollRow = 0;
                        rebuildFilteredList();
                        playClickSound();
                    }
                    return true;
                }
            }
            for (PillRect tp : holoTierPills) {
                if (tp.contains(rx, ry)) {
                    int newTier = "all".equals(tp.key()) ? 0 : Integer.parseInt(tp.key());
                    if (selectedTier != newTier) {
                        selectedTier = newTier;
                        scrollRow = 0;
                        rebuildFilteredList();
                        playClickSound();
                    }
                    return true;
                }
            }
            PillRect craftPill = getCraftablePillRect();
            if (craftPill.contains(rx, ry)) {
                craftableOnly = !craftableOnly;
                scrollRow = 0;
                rebuildFilteredList();
                playClickSound();
                return true;
            }

            if (rx >= HOLO_GRID_X && rx < HOLO_GRID_X + HOLO_COLS * (HOLO_CELL + HOLO_GAP)
                    && ry >= HOLO_GRID_Y && ry < HOLO_GRID_Y + HOLO_GRID_H) {
                int col = (int) ((rx - HOLO_GRID_X) / (HOLO_CELL + HOLO_GAP));
                int row = (int) ((ry - HOLO_GRID_Y) / (HOLO_CELL + HOLO_GAP));
                int cellX = col * (HOLO_CELL + HOLO_GAP);
                int cellY = row * (HOLO_CELL + HOLO_GAP);
                if (rx - HOLO_GRID_X - cellX < HOLO_CELL && ry - HOLO_GRID_Y - cellY < HOLO_CELL) {
                    int idx = (scrollRow + row) * HOLO_COLS + col;
                    if (idx >= 0 && idx < filteredRecipes.size()) {
                        TacticalWorkbenchRecipe clicked = filteredRecipes.get(idx);
                        if (clicked != selectedRecipe) {
                            selectedRecipe = clicked;
                            WorkbenchCameraController.triggerSelectImpulse();
                            this.calloutOverlay.onSelectionChanged();
                            pushPreviewState(true);
                        }
                        playClickSound();
                        return true;
                    }
                }
            }

            if (rx >= HOLO_SCROLLBAR_X - 2 && rx <= HOLO_SCROLLBAR_X + HOLO_SCROLLBAR_W + 2
                    && ry >= HOLO_GRID_Y && ry < HOLO_GRID_Y + HOLO_GRID_H) {
                draggingScrollbar = true;
                updateScrollFromMouse(pmy);
                return true;
            }

            if (isOverCraftBtn(pmx, pmy)) {
                triggerCraft(hasShiftDown() ? 4 : 1);
                return true;
            }
            if (isOverBatchBtn(pmx, pmy) && selectedRecipe != null && this.minecraft != null && this.minecraft.player != null) {
                Player player = this.minecraft.player;
                int max = selectedRecipe.maxCraftableBatches(player);
                if (player.isCreative() || max >= 2) {
                    triggerCraft(player.isCreative() ? 4 : Math.min(4, max));
                }
                return true;
            }
            return true;
        }

        double rx = mouseX - this.leftPos;
        double ry = mouseY - this.topPos;
        if (this.searchBox != null && (this.searchBox.mouseClicked(mouseX, mouseY, button)
                || (rx >= PANEL_W - 154 && rx < PANEL_W - 38 && ry >= 3 && ry < 17))) {
            this.searchBox.setFocused(true);
            this.setFocused(this.searchBox);
            return true;
        }
        if (this.searchBox != null) {
            this.searchBox.setFocused(false);
            if (this.getFocused() == this.searchBox) {
                this.setFocused(null);
            }
        }

        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        PillRect modeBtn = getModeToggleRect();
        if (modeBtn.contains(rx, ry)) {
            toggleWorkbenchMode();
            return true;
        }

        for (PillRect tab : categoryTabs) {
            if (tab.contains(rx, ry)) {
                if (!selectedCategory.equals(tab.key())) {
                    selectedCategory = tab.key();
                    scrollRow = 0;
                    rebuildFilteredList();
                    playClickSound();
                }
                return true;
            }
        }
        for (PillRect fac : factionPills) {
            if (fac.contains(rx, ry)) {
                if (!selectedFaction.equals(fac.key())) {
                    selectedFaction = fac.key();
                    scrollRow = 0;
                    rebuildFilteredList();
                    playClickSound();
                }
                return true;
            }
        }
        for (PillRect tp : tierPills) {
            if (tp.contains(rx, ry)) {
                int newTier = "all".equals(tp.key()) ? 0 : Integer.parseInt(tp.key());
                if (selectedTier != newTier) {
                    selectedTier = newTier;
                    scrollRow = 0;
                    rebuildFilteredList();
                    playClickSound();
                }
                return true;
            }
        }
        PillRect craftPill = getCraftablePillRect();
        if (craftPill.contains(rx, ry)) {
            craftableOnly = !craftableOnly;
            scrollRow = 0;
            rebuildFilteredList();
            playClickSound();
            return true;
        }

        if (rx >= GRID_X && rx < GRID_X + COLS * (CELL + GAP) && ry >= GRID_Y && ry < GRID_Y + GRID_H) {
            int col = (int) ((rx - GRID_X) / (CELL + GAP));
            int row = (int) ((ry - GRID_Y) / (CELL + GAP));
            int cellX = col * (CELL + GAP);
            int cellY = row * (CELL + GAP);
            if (rx - GRID_X - cellX < CELL && ry - GRID_Y - cellY < CELL) {
                int idx = (scrollRow + row) * COLS + col;
                if (idx >= 0 && idx < filteredRecipes.size()) {
                    TacticalWorkbenchRecipe clicked = filteredRecipes.get(idx);
                    if (clicked != selectedRecipe) {
                        selectedRecipe = clicked;
                        pushPreviewState(true);
                    }
                    playClickSound();
                    return true;
                }
            }
        }

        if (rx >= SCROLLBAR_X - 1 && rx <= SCROLLBAR_X + SCROLLBAR_W + 1 && ry >= GRID_Y && ry < GRID_Y + GRID_H) {
            draggingScrollbar = true;
            updateScrollFromMouse(mouseY);
            return true;
        }

        if (rx >= STAGE_X && rx < STAGE_X + STAGE_W && ry >= STAGE_Y && ry < STAGE_Y + STAGE_H) {
            draggingPreview = true;
            autoRotate = false;
            return true;
        }

        if (isOverCraftBtn(mouseX, mouseY)) {
            triggerCraft(hasShiftDown() ? 4 : 1);
            return true;
        }
        if (isOverBatchBtn(mouseX, mouseY) && selectedRecipe != null && this.minecraft != null && this.minecraft.player != null) {
            Player player = this.minecraft.player;
            int max = selectedRecipe.maxCraftableBatches(player);
            if (player.isCreative() || max >= 2) {
                triggerCraft(player.isCreative() ? 4 : Math.min(4, max));
            }
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && draggingScrollbar) {
            if (immersiveMode) {
                holoTransform.screenToPanel(mouseX, mouseY, this.mappedCursor);
                updateScrollFromMouse(this.mappedCursor[1]);
            } else {
                updateScrollFromMouse(mouseY);
            }
            return true;
        }
        if (button == 0 && draggingPreview) {
            previewYaw = (previewYaw + (float) dragX * (immersiveMode ? 1.15F : 1.4F)) % 360.0F;
            previewPitch = Mth.clamp(previewPitch - (float) dragY * (immersiveMode ? 0.85F : 1.1F), -55.0F, 65.0F);
            pushPreviewState(true);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            boolean wasDraggingPreview = draggingPreview;
            draggingScrollbar = false;
            draggingPreview = false;
            if (wasDraggingPreview && selectedRecipe != null) {
                this.lastDragSyncMs = 0L;
                pushPreviewState(true);
            }
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.immersiveMode) {
            holoTransform.screenToPanel(mouseX, mouseY, this.mappedCursor);
            double rx = this.mappedCursor[0] - this.holoX;
            double ry = this.mappedCursor[1] - this.holoY;
            if (!isInsideHoloPanel(rx, ry)) {
                WorkbenchCameraController.adjustZoom(delta);
                return true;
            }
        }
        int max = getMaxScrollRow();
        if (max > 0) {
            int step = delta > 0 ? -1 : 1;
            scrollRow = Mth.clamp(scrollRow + step, 0, max);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    private void updateScrollFromMouse(double mouseY) {
        int max = getMaxScrollRow();
        if (max <= 0) {
            scrollRow = 0;
            return;
        }
        int gridTop = immersiveMode ? (this.holoY + HOLO_GRID_Y) : (this.topPos + GRID_Y);
        int gridH = immersiveMode ? HOLO_GRID_H : GRID_H;
        double rel = (mouseY - gridTop) / (double) gridH;
        scrollRow = Mth.clamp((int) Math.round(rel * max), 0, max);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.searchBox != null && this.searchBox.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.searchBox.setFocused(false);
                return true;
            }
            if (this.searchBox.keyPressed(keyCode, scanCode, modifiers) || this.searchBox.canConsumeInput()) {
                return true;
            }
            if (this.minecraft != null && this.minecraft.options.keyInventory.matches(keyCode, scanCode)) {
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (this.searchBox != null && this.searchBox.isFocused()) {
            return this.searchBox.charTyped(codePoint, modifiers);
        }
        return super.charTyped(codePoint, modifiers);
    }
}
