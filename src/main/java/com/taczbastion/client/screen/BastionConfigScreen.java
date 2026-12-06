package com.taczbastion.client.screen;

import com.taczbastion.BastionConfig;
import com.taczbastion.client.TaskLightSpotlightRenderer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * 模组游戏内战术终端风格设置界面（Mods -> TACZ: Bastion & Ordnance -> Config）：
 * 双标签页切换、双栏模块化战术卡片、独立遥测提示栏、动态雷达准星水印、Mil-Spec 边角框与状态指示灯。
 */
public final class BastionConfigScreen extends Screen {
    private static final int COL_BG_DARK = 0xEC060A0F;
    private static final int COL_PANEL = 0xDE0B121B;
    private static final int COL_CARD_IDLE = 0xCC101A24;
    private static final int COL_CARD_HOVER = 0xEB162738;
    private static final int COL_CYAN = 0xFF38BDF8;
    private static final int COL_CYAN_DIM = 0x5538BDF8;
    private static final int COL_BORDER_IDLE = 0xFF1B3042;
    private static final int COL_AMBER = 0xFFF59E0B;
    private static final int COL_GREEN = 0xFF22C55E;
    private static final int COL_MUTED = 0xFF64748B;
    private static final int COL_TEXT = 0xFFE2E8F0;

    private static final Integer[] BASE_SPEED_PRESETS = {650, 820, 950, 1100};
    private static final Integer[] AUX_SPEED_PRESETS = {380, 480, 560, 680};

    private static final double[] EXPLOSIVE_RADIUS_PRESETS = {0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0};
    private static final double[] EXPLOSIVE_DAMAGE_PRESETS = {0.0, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0};
    private static final double[] EXPLOSIVE_KNOCKBACK_PRESETS = {0.0, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0};
    private static final double[] FLASHBANG_RADIUS_PRESETS = {0.35, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0};
    private static final double[] FLASHBANG_DURATION_PRESETS = {0.25, 0.5, 0.75, 1.0, 1.5, 2.0};
    private static final double[] FLASHBANG_INTENSITY_PRESETS = {0.0, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0};
    private static final double[] SMOKE_RADIUS_PRESETS = {0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 2.5};
    private static final double[] SMOKE_DURATION_PRESETS = {0.5, 0.75, 1.0, 1.5, 2.0, 3.0};
    private static final double[] TEAR_GAS_DAMAGE_PRESETS = {0.0, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0};
    private static final double[] FIRE_RADIUS_PRESETS = {0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 2.5};
    private static final double[] FIRE_DAMAGE_PRESETS = {0.0, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0};
    private static final double[] FUSE_TIME_PRESETS = {0.5, 0.75, 1.0, 1.25, 1.5, 2.0};
    private static final Integer[] FAST_POUCH_LIMIT_PRESETS = {1, 2, 4, 0};
    private static final Integer[] CRATE_SLOT_LIMIT_PRESETS = {8, 16, 32, 64};
    private static final double[] LOOT_CHANCE_PRESETS = {0.0, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0};
    private static final double[] TINNITUS_VOLUME_PRESETS = {0.0, 0.25, 0.5, 0.75, 0.85, 1.0};

    private final Screen parent;
    private final List<TacticalCardButton> cards = new ArrayList<>();
    private int activeTab = 0;

    // Tab 0: 护具与光学设置
    private boolean monocularRealistic;
    private boolean nvgThirdPerson;
    private boolean hideJacket;
    private BastionConfig.HelmetOverlayMode helmetOverlayMode;
    private BastionConfig.TaskLightVolumetricQuality volumetricQuality;
    private boolean allowBrokenHelmetModules;
    private int nvgBaseMs;
    private int nvgAuxMs;
    private boolean flashbangDarkMode;
    private BastionConfig.BlastDestructionMode blastDestructionMode;

    // Tab 1: 爆破、冲击波与闪光设置
    private double explosiveRadiusScale;
    private double explosiveDamageScale;
    private boolean airburstEnabled;
    private double explosiveKnockbackScale;
    private boolean shockwaveAffectsEntities;
    private boolean grenadeSympatheticDetonation;
    private double flashbangRadiusScale;
    private double flashbangDurationScale;
    private double flashbangIntensityScale;
    private boolean flashbangIndirectBounce;

    // Tab 2: 烟雾、燃烧与携弹量设置
    private double smokeRadiusScale;
    private double smokeDurationScale;
    private boolean shockwaveDispersesSmoke;
    private boolean smokeExtinguishFire;
    private double tearGasDamageScale;
    private double fireRadiusScale;
    private double fireDamageScale;
    private double grenadeFuseTimeScale;
    private BastionConfig.GrenadeStackMode grenadeStackMode;
    private int fastPouchGrenadeLimit;

    // Tab 3: 生存、世界规则与本地交互设置
    private boolean lootInjectionEnabled;
    private double lootInjectionChanceScale;
    private boolean ordnanceTerrainDestruction;
    private int ordnanceCrateSlotLimit;
    private boolean immersiveWorkbenchCamera;
    private boolean immersiveHelmetInspect;
    private boolean immersiveArmorInspect;
    private boolean realisticVisorOverlay;
    private double tinnitusVolumeScale;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;

    public BastionConfigScreen(Screen parent) {
        super(Component.translatable("gui.tacz_bnb.config.title"));
        this.parent = parent;
        loadFromConfig();
    }

    private static boolean isCommonLocked() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && !mc.hasSingleplayerServer();
    }

    private void loadFromConfig() {
        boolean clientLoaded = BastionConfig.CLIENT_SPEC.isLoaded();
        boolean commonLoaded = BastionConfig.SPEC.isLoaded();

        this.monocularRealistic = clientLoaded ? BastionConfig.MONOCULAR_REALISTIC_VIEW.get() : true;
        this.nvgThirdPerson = clientLoaded ? BastionConfig.NVG_IN_THIRD_PERSON.get() : false;
        this.hideJacket = clientLoaded ? BastionConfig.HIDE_JACKET_WITH_ARMOR.get() : true;
        this.helmetOverlayMode = clientLoaded ? BastionConfig.HELMET_OVERLAY_MODE.get() : BastionConfig.HelmetOverlayMode.MASK;
        this.volumetricQuality = clientLoaded ? BastionConfig.TASK_LIGHT_VOLUMETRIC_QUALITY.get() : BastionConfig.TaskLightVolumetricQuality.AUTO;
        this.allowBrokenHelmetModules = commonLoaded ? BastionConfig.ALLOW_MODULES_ON_BROKEN_HELMET.get() : false;
        this.nvgBaseMs = clientLoaded ? BastionConfig.NVG_FLIP_SPEED_BASE_MS.get() : 820;
        this.nvgAuxMs = clientLoaded ? BastionConfig.NVG_FLIP_SPEED_AUX_MS.get() : 560;
        this.flashbangDarkMode = clientLoaded ? BastionConfig.FLASHBANG_DARK_MODE.get() : false;
        this.blastDestructionMode = commonLoaded ? BastionConfig.BLAST_DESTRUCTION_MODE.get() : BastionConfig.BlastDestructionMode.TACTICAL;

        this.explosiveRadiusScale = commonLoaded ? BastionConfig.EXPLOSIVE_RADIUS_SCALE.get() : 1.0;
        this.explosiveDamageScale = commonLoaded ? BastionConfig.EXPLOSIVE_DAMAGE_SCALE.get() : 1.0;
        this.airburstEnabled = commonLoaded ? BastionConfig.AIRBURST_ENABLED.get() : true;
        this.explosiveKnockbackScale = commonLoaded ? BastionConfig.EXPLOSIVE_KNOCKBACK_SCALE.get() : 1.0;
        this.shockwaveAffectsEntities = commonLoaded ? BastionConfig.SHOCKWAVE_AFFECTS_ENTITIES.get() : true;
        this.grenadeSympatheticDetonation = commonLoaded ? BastionConfig.GRENADE_SYMPATHETIC_DETONATION.get() : true;
        this.flashbangRadiusScale = commonLoaded ? BastionConfig.FLASHBANG_RADIUS_SCALE.get() : 1.0;
        this.flashbangDurationScale = commonLoaded ? BastionConfig.FLASHBANG_DURATION_SCALE.get() : 1.0;
        this.flashbangIntensityScale = commonLoaded ? BastionConfig.FLASHBANG_INTENSITY_SCALE.get() : 1.0;
        this.flashbangIndirectBounce = commonLoaded ? BastionConfig.FLASHBANG_INDIRECT_BOUNCE.get() : true;

        this.smokeRadiusScale = commonLoaded ? BastionConfig.SMOKE_RADIUS_SCALE.get() : 1.0;
        this.smokeDurationScale = commonLoaded ? BastionConfig.SMOKE_DURATION_SCALE.get() : 1.0;
        this.shockwaveDispersesSmoke = commonLoaded ? BastionConfig.SHOCKWAVE_DISPERSES_SMOKE.get() : true;
        this.smokeExtinguishFire = commonLoaded ? BastionConfig.SMOKE_EXTINGUISH_FIRE.get() : true;
        this.tearGasDamageScale = commonLoaded ? BastionConfig.TEAR_GAS_DAMAGE_SCALE.get() : 1.0;
        this.fireRadiusScale = commonLoaded ? BastionConfig.FIRE_RADIUS_SCALE.get() : 1.0;
        this.fireDamageScale = commonLoaded ? BastionConfig.FIRE_DAMAGE_SCALE.get() : 1.0;
        this.grenadeFuseTimeScale = commonLoaded ? BastionConfig.GRENADE_FUSE_TIME_SCALE.get() : 1.0;
        this.grenadeStackMode = commonLoaded ? BastionConfig.GRENADE_STACK_MODE.get() : BastionConfig.GrenadeStackMode.TACTICAL_3_6;
        this.fastPouchGrenadeLimit = commonLoaded ? BastionConfig.FAST_POUCH_GRENADE_LIMIT.get() : 2;
        this.lootInjectionEnabled = commonLoaded ? BastionConfig.LOOT_INJECTION_ENABLED.get() : true;
        this.lootInjectionChanceScale = commonLoaded ? BastionConfig.LOOT_INJECTION_CHANCE_SCALE.get() : 1.0;
        this.ordnanceTerrainDestruction = commonLoaded ? BastionConfig.ORDNANCE_TERRAIN_DESTRUCTION.get() : true;
        this.ordnanceCrateSlotLimit = commonLoaded ? BastionConfig.ORDNANCE_CRATE_SLOT_LIMIT.get() : 16;
        this.immersiveWorkbenchCamera = clientLoaded ? BastionConfig.IMMERSIVE_WORKBENCH_CAMERA.get() : true;
        this.immersiveHelmetInspect = clientLoaded ? BastionConfig.IMMERSIVE_HELMET_INSPECT.get() : true;
        this.immersiveArmorInspect = clientLoaded ? BastionConfig.IMMERSIVE_ARMOR_INSPECT.get() : true;
        this.realisticVisorOverlay = clientLoaded ? BastionConfig.REALISTIC_VISOR_OVERLAY.get() : true;
        this.tinnitusVolumeScale = clientLoaded ? BastionConfig.TINNITUS_VOLUME_SCALE.get() : 0.85;
    }

    private void resetDefaults() {
        this.monocularRealistic = true;
        this.nvgThirdPerson = false;
        this.hideJacket = true;
        this.helmetOverlayMode = BastionConfig.HelmetOverlayMode.MASK;
        this.volumetricQuality = BastionConfig.TaskLightVolumetricQuality.AUTO;
        this.nvgBaseMs = 820;
        this.nvgAuxMs = 560;
        this.flashbangDarkMode = false;
        this.immersiveWorkbenchCamera = true;
        this.immersiveHelmetInspect = true;
        this.immersiveArmorInspect = true;
        this.realisticVisorOverlay = true;
        this.tinnitusVolumeScale = 0.85;

        if (!isCommonLocked()) {
            this.allowBrokenHelmetModules = false;
            this.blastDestructionMode = BastionConfig.BlastDestructionMode.TACTICAL;

            this.explosiveRadiusScale = 1.0;
            this.explosiveDamageScale = 1.0;
            this.airburstEnabled = true;
            this.explosiveKnockbackScale = 1.0;
            this.shockwaveAffectsEntities = true;
            this.grenadeSympatheticDetonation = true;
            this.flashbangRadiusScale = 1.0;
            this.flashbangDurationScale = 1.0;
            this.flashbangIntensityScale = 1.0;
            this.flashbangIndirectBounce = true;

            this.smokeRadiusScale = 1.0;
            this.smokeDurationScale = 1.0;
            this.shockwaveDispersesSmoke = true;
            this.smokeExtinguishFire = true;
            this.tearGasDamageScale = 1.0;
            this.fireRadiusScale = 1.0;
            this.fireDamageScale = 1.0;
            this.grenadeFuseTimeScale = 1.0;
            this.grenadeStackMode = BastionConfig.GrenadeStackMode.TACTICAL_3_6;
            this.fastPouchGrenadeLimit = 2;
            this.lootInjectionEnabled = true;
            this.lootInjectionChanceScale = 1.0;
            this.ordnanceTerrainDestruction = true;
            this.ordnanceCrateSlotLimit = 16;
        }
    }

    @Override
    protected void init() {
        this.cards.clear();
        this.panelW = Math.min(548, Math.max(380, this.width - 28));
        this.panelH = Math.min(334, Math.max(248, this.height - 14));
        this.panelX = (this.width - this.panelW) / 2;
        this.panelY = (this.height - this.panelH) / 2;

        int colGap = 14;
        int sidePad = 16;
        int colW = (this.panelW - sidePad * 2 - colGap) / 2;
        int leftX = this.panelX + sidePad;
        int rightX = leftX + colW + colGap;

        int tabY = this.panelY + 34;
        int tabH = 16;
        int tabGap = 6;
        int totalInnerW = this.panelW - sidePad * 2;
        int tabW = (totalInnerW - tabGap * 3) / 4;
        int lastTabW = totalInnerW - (tabW + tabGap) * 3;
        this.addRenderableWidget(new TacticalTabButton(
                leftX, tabY, tabW, tabH,
                Component.translatable("gui.tacz_bnb.config.tab.gear"),
                0
        ));
        this.addRenderableWidget(new TacticalTabButton(
                leftX + tabW + tabGap, tabY, tabW, tabH,
                Component.translatable("gui.tacz_bnb.config.tab.blast"),
                1
        ));
        this.addRenderableWidget(new TacticalTabButton(
                leftX + (tabW + tabGap) * 2, tabY, tabW, tabH,
                Component.translatable("gui.tacz_bnb.config.tab.smoke"),
                2
        ));
        this.addRenderableWidget(new TacticalTabButton(
                leftX + (tabW + tabGap) * 3, tabY, lastTabW, tabH,
                Component.translatable("gui.tacz_bnb.config.tab.survival"),
                3
        ));

        int rowStartY = this.panelY + 66;
        int infoTop = this.panelY + this.panelH - 62;
        int availH = Math.max(104, infoTop - 6 - rowStartY);
        int rowGap = Math.min(31, availH / 5);
        int cardH = Math.min(26, Math.max(18, rowGap - 4));

        boolean commonLocked = isCommonLocked();
        if (this.activeTab == 0) {
            buildGearAndOpticsCards(leftX, rightX, colW, rowStartY, rowGap, cardH);
        } else if (this.activeTab == 1) {
            buildBlastAndShockwaveCards(leftX, rightX, colW, rowStartY, rowGap, cardH);
            if (commonLocked) {
                for (TacticalCardButton card : this.cards) {
                    card.active = false;
                }
            }
        } else if (this.activeTab == 2) {
            buildSmokeAndFireCards(leftX, rightX, colW, rowStartY, rowGap, cardH);
            if (commonLocked) {
                for (TacticalCardButton card : this.cards) {
                    card.active = false;
                }
            }
        } else {
            buildSurvivalAndLootCards(leftX, rightX, colW, rowStartY, rowGap, cardH);
        }

        // 底部独立操作栏（位于遥测提示栏下方，绝不遮挡文字）
        int btnY = this.panelY + this.panelH - 28;
        int doneW = 136;
        int resetW = 92;
        this.addRenderableWidget(new TacticalActionButton(
                this.panelX + this.panelW - sidePad - doneW, btnY, doneW, 20,
                CommonComponents.GUI_DONE, true, this::saveAndClose
        ));
        TacticalActionButton resetBtn = new TacticalActionButton(
                this.panelX + this.panelW - sidePad - doneW - 8 - resetW, btnY, resetW, 20,
                Component.translatable("controls.reset"), false, this::resetDefaults
        );
        resetBtn.active = (this.activeTab == 0 || this.activeTab == 3) || !commonLocked;
        this.addRenderableWidget(resetBtn);
    }

    private void buildGearAndOpticsCards(int leftX, int rightX, int colW, int rowStartY, int rowGap, int cardH) {
        // 左栏：光学与渲染系统
        addCard(new TacticalCardButton(
                leftX, rowStartY, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.monocular_view"),
                () -> Component.translatable(this.monocularRealistic
                        ? "gui.tacz_bnb.config.monocular_view.realistic"
                        : "gui.tacz_bnb.config.monocular_view.classic"),
                () -> this.monocularRealistic ? COL_CYAN : COL_AMBER,
                () -> this.monocularRealistic = !this.monocularRealistic,
                null
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.nvg_third_person"),
                () -> onOffText(this.nvgThirdPerson),
                () -> this.nvgThirdPerson ? COL_GREEN : COL_MUTED,
                () -> this.nvgThirdPerson = !this.nvgThirdPerson,
                null
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap * 2, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.hide_jacket"),
                () -> onOffText(this.hideJacket),
                () -> this.hideJacket ? COL_GREEN : COL_MUTED,
                () -> this.hideJacket = !this.hideJacket,
                null
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap * 3, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.helmet_overlay"),
                () -> Component.translatable("gui.tacz_bnb.config.helmet_overlay." + this.helmetOverlayMode.name().toLowerCase(Locale.ROOT)),
                () -> this.helmetOverlayMode == BastionConfig.HelmetOverlayMode.NONE ? COL_MUTED : COL_CYAN,
                () -> {
                    BastionConfig.HelmetOverlayMode[] vals = BastionConfig.HelmetOverlayMode.values();
                    this.helmetOverlayMode = vals[(this.helmetOverlayMode.ordinal() + 1) % vals.length];
                },
                null
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap * 4, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.flashbang_dark_mode"),
                () -> onOffText(this.flashbangDarkMode),
                () -> this.flashbangDarkMode ? COL_CYAN : COL_MUTED,
                () -> this.flashbangDarkMode = !this.flashbangDarkMode,
                "gui.tacz_bnb.config.flashbang_dark_mode.hint"
        ));

        // 右栏：硬件与破坏规则
        addCard(new TacticalCardButton(
                rightX, rowStartY, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.volumetric_quality"),
                () -> {
                    if (this.volumetricQuality == BastionConfig.TaskLightVolumetricQuality.AUTO) {
                        BastionConfig.TaskLightVolumetricQuality detected = TaskLightSpotlightRenderer.getDetectedAutoQuality();
                        return Component.translatable(
                                "gui.tacz_bnb.config.volumetric_quality.auto",
                                Component.translatable("gui.tacz_bnb.config.volumetric_quality." + detected.name().toLowerCase(Locale.ROOT))
                        );
                    }
                    return Component.translatable("gui.tacz_bnb.config.volumetric_quality." + this.volumetricQuality.name().toLowerCase(Locale.ROOT));
                },
                () -> this.volumetricQuality == BastionConfig.TaskLightVolumetricQuality.OFF ? COL_MUTED : COL_CYAN,
                () -> {
                    BastionConfig.TaskLightVolumetricQuality[] vals = BastionConfig.TaskLightVolumetricQuality.values();
                    this.volumetricQuality = vals[(this.volumetricQuality.ordinal() + 1) % vals.length];
                },
                null
        ));

        addCommonCard(new TacticalCardButton(
                rightX, rowStartY + rowGap, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.allow_broken_helmet_modules"),
                () -> onOffText(this.allowBrokenHelmetModules),
                () -> this.allowBrokenHelmetModules ? COL_AMBER : COL_MUTED,
                () -> this.allowBrokenHelmetModules = !this.allowBrokenHelmetModules,
                null
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 2, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.nvg_speed_base"),
                () -> Component.literal(this.nvgBaseMs + " ms"),
                () -> COL_AMBER,
                () -> this.nvgBaseMs = nextPreset(BASE_SPEED_PRESETS, this.nvgBaseMs),
                null
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 3, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.nvg_speed_aux"),
                () -> Component.literal(this.nvgAuxMs + " ms"),
                () -> COL_AMBER,
                () -> this.nvgAuxMs = nextPreset(AUX_SPEED_PRESETS, this.nvgAuxMs),
                null
        ));

        addCommonCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 4, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_destruction"),
                () -> Component.translatable("gui.tacz_bnb.config.blast_destruction." + this.blastDestructionMode.name().toLowerCase(Locale.ROOT)),
                () -> switch (this.blastDestructionMode) {
                    case TACTICAL -> COL_CYAN;
                    case FULL -> COL_AMBER;
                    case NONE -> COL_MUTED;
                },
                () -> {
                    BastionConfig.BlastDestructionMode[] vals = BastionConfig.BlastDestructionMode.values();
                    this.blastDestructionMode = vals[(this.blastDestructionMode.ordinal() + 1) % vals.length];
                },
                "gui.tacz_bnb.config.blast_destruction.hint"
        ));
    }

    private void buildBlastAndShockwaveCards(int leftX, int rightX, int colW, int rowStartY, int rowGap, int cardH) {
        // 左栏：爆破、空爆与物理冲击波
        addCard(new TacticalCardButton(
                leftX, rowStartY, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_explosive_radius"),
                () -> Component.literal(formatScaleBadge(this.explosiveRadiusScale)),
                () -> scaleAccent(this.explosiveRadiusScale),
                () -> this.explosiveRadiusScale = nextDoublePreset(EXPLOSIVE_RADIUS_PRESETS, this.explosiveRadiusScale),
                "gui.tacz_bnb.config.blast_explosive_radius.hint"
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_explosive_damage"),
                () -> Component.literal(formatScaleBadge(this.explosiveDamageScale)),
                () -> scaleAccent(this.explosiveDamageScale),
                () -> this.explosiveDamageScale = nextDoublePreset(EXPLOSIVE_DAMAGE_PRESETS, this.explosiveDamageScale),
                "gui.tacz_bnb.config.blast_explosive_damage.hint"
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap * 2, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_airburst"),
                () -> onOffText(this.airburstEnabled),
                () -> this.airburstEnabled ? COL_GREEN : COL_MUTED,
                () -> this.airburstEnabled = !this.airburstEnabled,
                "gui.tacz_bnb.config.blast_airburst.hint"
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap * 3, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_knockback_scale"),
                () -> Component.literal(formatScaleBadge(this.explosiveKnockbackScale)),
                () -> scaleAccent(this.explosiveKnockbackScale),
                () -> this.explosiveKnockbackScale = nextDoublePreset(EXPLOSIVE_KNOCKBACK_PRESETS, this.explosiveKnockbackScale),
                "gui.tacz_bnb.config.blast_knockback_scale.hint"
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap * 4, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_shockwave_entities"),
                () -> onOffText(this.shockwaveAffectsEntities),
                () -> this.shockwaveAffectsEntities ? COL_GREEN : COL_MUTED,
                () -> this.shockwaveAffectsEntities = !this.shockwaveAffectsEntities,
                "gui.tacz_bnb.config.blast_shockwave_entities.hint"
        ));

        // 右栏：连锁殉爆与闪光震撼设置
        addCard(new TacticalCardButton(
                rightX, rowStartY, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_sympathetic_det"),
                () -> onOffText(this.grenadeSympatheticDetonation),
                () -> this.grenadeSympatheticDetonation ? COL_GREEN : COL_MUTED,
                () -> this.grenadeSympatheticDetonation = !this.grenadeSympatheticDetonation,
                "gui.tacz_bnb.config.blast_sympathetic_det.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_flash_radius"),
                () -> Component.literal(formatScaleBadge(this.flashbangRadiusScale)),
                () -> scaleAccent(this.flashbangRadiusScale),
                () -> this.flashbangRadiusScale = nextDoublePreset(FLASHBANG_RADIUS_PRESETS, this.flashbangRadiusScale),
                "gui.tacz_bnb.config.blast_flash_radius.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 2, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_flash_duration"),
                () -> Component.literal(formatScaleBadge(this.flashbangDurationScale)),
                () -> scaleAccent(this.flashbangDurationScale),
                () -> this.flashbangDurationScale = nextDoublePreset(FLASHBANG_DURATION_PRESETS, this.flashbangDurationScale),
                "gui.tacz_bnb.config.blast_flash_duration.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 3, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_flash_intensity"),
                () -> Component.literal(formatScaleBadge(this.flashbangIntensityScale)),
                () -> scaleAccent(this.flashbangIntensityScale),
                () -> this.flashbangIntensityScale = nextDoublePreset(FLASHBANG_INTENSITY_PRESETS, this.flashbangIntensityScale),
                "gui.tacz_bnb.config.blast_flash_intensity.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 4, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_flash_bounce"),
                () -> onOffText(this.flashbangIndirectBounce),
                () -> this.flashbangIndirectBounce ? COL_GREEN : COL_MUTED,
                () -> this.flashbangIndirectBounce = !this.flashbangIndirectBounce,
                "gui.tacz_bnb.config.blast_flash_bounce.hint"
        ));
    }

    private void buildSmokeAndFireCards(int leftX, int rightX, int colW, int rowStartY, int rowGap, int cardH) {
        // 左栏：烟雾、破烟与催泪瓦斯
        addCard(new TacticalCardButton(
                leftX, rowStartY, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_smoke_radius"),
                () -> Component.literal(formatScaleBadge(this.smokeRadiusScale)),
                () -> scaleAccent(this.smokeRadiusScale),
                () -> this.smokeRadiusScale = nextDoublePreset(SMOKE_RADIUS_PRESETS, this.smokeRadiusScale),
                "gui.tacz_bnb.config.blast_smoke_radius.hint"
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_smoke_duration"),
                () -> Component.literal(formatScaleBadge(this.smokeDurationScale)),
                () -> scaleAccent(this.smokeDurationScale),
                () -> this.smokeDurationScale = nextDoublePreset(SMOKE_DURATION_PRESETS, this.smokeDurationScale),
                "gui.tacz_bnb.config.blast_smoke_duration.hint"
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap * 2, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_shockwave_smoke"),
                () -> onOffText(this.shockwaveDispersesSmoke),
                () -> this.shockwaveDispersesSmoke ? COL_GREEN : COL_MUTED,
                () -> this.shockwaveDispersesSmoke = !this.shockwaveDispersesSmoke,
                "gui.tacz_bnb.config.blast_shockwave_smoke.hint"
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap * 3, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_smoke_extinguish"),
                () -> onOffText(this.smokeExtinguishFire),
                () -> this.smokeExtinguishFire ? COL_GREEN : COL_MUTED,
                () -> this.smokeExtinguishFire = !this.smokeExtinguishFire,
                "gui.tacz_bnb.config.blast_smoke_extinguish.hint"
        ));

        addCard(new TacticalCardButton(
                leftX, rowStartY + rowGap * 4, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_tear_damage"),
                () -> Component.literal(formatScaleBadge(this.tearGasDamageScale)),
                () -> scaleAccent(this.tearGasDamageScale),
                () -> this.tearGasDamageScale = nextDoublePreset(TEAR_GAS_DAMAGE_PRESETS, this.tearGasDamageScale),
                "gui.tacz_bnb.config.blast_tear_damage.hint"
        ));

        // 右栏：燃烧、引信与手雷堆叠携行
        addCard(new TacticalCardButton(
                rightX, rowStartY, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_fire_radius"),
                () -> Component.literal(formatScaleBadge(this.fireRadiusScale)),
                () -> scaleAccent(this.fireRadiusScale),
                () -> this.fireRadiusScale = nextDoublePreset(FIRE_RADIUS_PRESETS, this.fireRadiusScale),
                "gui.tacz_bnb.config.blast_fire_radius.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_fire_damage"),
                () -> Component.literal(formatScaleBadge(this.fireDamageScale)),
                () -> scaleAccent(this.fireDamageScale),
                () -> this.fireDamageScale = nextDoublePreset(FIRE_DAMAGE_PRESETS, this.fireDamageScale),
                "gui.tacz_bnb.config.blast_fire_damage.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 2, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_fuse_scale"),
                () -> Component.literal(formatScaleBadge(this.grenadeFuseTimeScale)),
                () -> scaleAccent(this.grenadeFuseTimeScale),
                () -> this.grenadeFuseTimeScale = nextDoublePreset(FUSE_TIME_PRESETS, this.grenadeFuseTimeScale),
                "gui.tacz_bnb.config.blast_fuse_scale.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 3, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_stack_mode"),
                () -> Component.translatable("gui.tacz_bnb.config.blast_stack_mode." + this.grenadeStackMode.name().toLowerCase(Locale.ROOT)),
                () -> switch (this.grenadeStackMode) {
                    case TACTICAL_3_6 -> COL_CYAN;
                    case HARDCORE_1 -> COL_AMBER;
                    case RELAXED_6_12 -> COL_GREEN;
                },
                () -> {
                    BastionConfig.GrenadeStackMode[] vals = BastionConfig.GrenadeStackMode.values();
                    this.grenadeStackMode = vals[(this.grenadeStackMode.ordinal() + 1) % vals.length];
                },
                "gui.tacz_bnb.config.blast_stack_mode.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 4, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.blast_pouch_limit"),
                () -> this.fastPouchGrenadeLimit <= 0
                        ? Component.translatable("gui.tacz_bnb.config.blast_pouch_limit.unlimited")
                        : Component.translatable("gui.tacz_bnb.config.blast_pouch_limit.count", this.fastPouchGrenadeLimit),
                () -> {
                    if (this.fastPouchGrenadeLimit <= 0) {
                        return COL_GREEN;
                    }
                    return this.fastPouchGrenadeLimit == 2 ? COL_CYAN : COL_AMBER;
                },
                () -> this.fastPouchGrenadeLimit = nextPreset(FAST_POUCH_LIMIT_PRESETS, this.fastPouchGrenadeLimit),
                "gui.tacz_bnb.config.blast_pouch_limit.hint"
        ));
    }

    private void buildSurvivalAndLootCards(int leftX, int rightX, int colW, int rowStartY, int rowGap, int cardH) {
        // 左栏：生存与世界规则（Common，联机由服务端决定）
        addCommonCard(new TacticalCardButton(
                leftX, rowStartY, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.loot_enabled"),
                () -> onOffText(this.lootInjectionEnabled),
                () -> this.lootInjectionEnabled ? COL_GREEN : COL_MUTED,
                () -> this.lootInjectionEnabled = !this.lootInjectionEnabled,
                "gui.tacz_bnb.config.loot_enabled.hint"
        ));

        addCommonCard(new TacticalCardButton(
                leftX, rowStartY + rowGap, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.loot_chance_scale"),
                () -> Component.literal(formatScaleBadge(this.lootInjectionChanceScale)),
                () -> scaleAccent(this.lootInjectionChanceScale),
                () -> this.lootInjectionChanceScale = nextDoublePreset(LOOT_CHANCE_PRESETS, this.lootInjectionChanceScale),
                "gui.tacz_bnb.config.loot_chance_scale.hint"
        ));

        addCommonCard(new TacticalCardButton(
                leftX, rowStartY + rowGap * 2, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.ordnance_terrain"),
                () -> onOffText(this.ordnanceTerrainDestruction),
                () -> this.ordnanceTerrainDestruction ? COL_AMBER : COL_MUTED,
                () -> this.ordnanceTerrainDestruction = !this.ordnanceTerrainDestruction,
                "gui.tacz_bnb.config.ordnance_terrain.hint"
        ));

        addCommonCard(new TacticalCardButton(
                leftX, rowStartY + rowGap * 3, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.crate_slot_limit"),
                () -> Component.literal("×" + this.ordnanceCrateSlotLimit),
                () -> this.ordnanceCrateSlotLimit == 16 ? COL_CYAN : COL_AMBER,
                () -> this.ordnanceCrateSlotLimit = nextPreset(CRATE_SLOT_LIMIT_PRESETS, this.ordnanceCrateSlotLimit),
                "gui.tacz_bnb.config.crate_slot_limit.hint"
        ));

        // 右栏：工作台与感官（Client，本地随时可改）
        addCard(new TacticalCardButton(
                rightX, rowStartY, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.immersive_workbench"),
                () -> onOffText(this.immersiveWorkbenchCamera),
                () -> this.immersiveWorkbenchCamera ? COL_CYAN : COL_MUTED,
                () -> this.immersiveWorkbenchCamera = !this.immersiveWorkbenchCamera,
                "gui.tacz_bnb.config.immersive_workbench.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.realistic_visor"),
                () -> onOffText(this.realisticVisorOverlay),
                () -> this.realisticVisorOverlay ? COL_CYAN : COL_MUTED,
                () -> this.realisticVisorOverlay = !this.realisticVisorOverlay,
                "gui.tacz_bnb.config.realistic_visor.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 2, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.tinnitus_volume"),
                () -> Component.literal(Math.round(this.tinnitusVolumeScale * 100.0) + "%"),
                () -> {
                    if (this.tinnitusVolumeScale <= 0.001) {
                        return COL_MUTED;
                    }
                    return Math.abs(this.tinnitusVolumeScale - 0.85) < 0.02 ? COL_CYAN : COL_AMBER;
                },
                () -> this.tinnitusVolumeScale = nextDoublePreset(TINNITUS_VOLUME_PRESETS, this.tinnitusVolumeScale),
                "gui.tacz_bnb.config.tinnitus_volume.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 3, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.immersive_helmet_inspect"),
                () -> onOffText(this.immersiveHelmetInspect),
                () -> this.immersiveHelmetInspect ? COL_CYAN : COL_MUTED,
                () -> this.immersiveHelmetInspect = !this.immersiveHelmetInspect,
                "gui.tacz_bnb.config.immersive_helmet_inspect.hint"
        ));

        addCard(new TacticalCardButton(
                rightX, rowStartY + rowGap * 4, colW, cardH,
                Component.translatable("gui.tacz_bnb.config.immersive_armor_inspect"),
                () -> onOffText(this.immersiveArmorInspect),
                () -> this.immersiveArmorInspect ? COL_CYAN : COL_MUTED,
                () -> this.immersiveArmorInspect = !this.immersiveArmorInspect,
                "gui.tacz_bnb.config.immersive_armor_inspect.hint"
        ));
    }

    private void addCard(TacticalCardButton card) {
        this.cards.add(card);
        this.addRenderableWidget(card);
    }

    private void addCommonCard(TacticalCardButton card) {
        card.active = !isCommonLocked();
        addCard(card);
    }

    private static Component onOffText(boolean enabled) {
        return enabled ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
    }

    private static int scaleAccent(double val) {
        if (val <= 0.001) {
            return COL_MUTED;
        }
        return Math.abs(val - 1.0) < 0.02 ? COL_CYAN : COL_AMBER;
    }

    private static String formatScaleBadge(double val) {
        if (Math.abs(val * 10.0 - Math.round(val * 10.0)) < 1.0E-4) {
            return String.format(Locale.ROOT, "%.1fx", val);
        }
        return String.format(Locale.ROOT, "%.2fx", val);
    }

    private static int nextPreset(Integer[] presets, int current) {
        int bestIdx = 0;
        int bestDiff = Math.abs(current - presets[0]);
        for (int i = 1; i < presets.length; i++) {
            int d = Math.abs(current - presets[i]);
            if (d < bestDiff) {
                bestIdx = i;
                bestDiff = d;
            }
        }
        return presets[(bestIdx + 1) % presets.length];
    }

    private static double nextDoublePreset(double[] presets, double current) {
        int bestIdx = 0;
        double bestDiff = Math.abs(current - presets[0]);
        for (int i = 1; i < presets.length; i++) {
            double d = Math.abs(current - presets[i]);
            if (d < bestDiff) {
                bestIdx = i;
                bestDiff = d;
            }
        }
        return presets[(bestIdx + 1) % presets.length];
    }

    private void saveAndClose() {
        if (BastionConfig.CLIENT_SPEC.isLoaded()) {
            boolean clientDirty = false;
            if (BastionConfig.MONOCULAR_REALISTIC_VIEW.get() != this.monocularRealistic) {
                BastionConfig.MONOCULAR_REALISTIC_VIEW.set(this.monocularRealistic);
                clientDirty = true;
            }
            if (BastionConfig.NVG_IN_THIRD_PERSON.get() != this.nvgThirdPerson) {
                BastionConfig.NVG_IN_THIRD_PERSON.set(this.nvgThirdPerson);
                clientDirty = true;
            }
            if (BastionConfig.HIDE_JACKET_WITH_ARMOR.get() != this.hideJacket) {
                BastionConfig.HIDE_JACKET_WITH_ARMOR.set(this.hideJacket);
                clientDirty = true;
            }
            if (BastionConfig.HELMET_OVERLAY_MODE.get() != this.helmetOverlayMode) {
                BastionConfig.HELMET_OVERLAY_MODE.set(this.helmetOverlayMode);
                clientDirty = true;
            }
            if (BastionConfig.TASK_LIGHT_VOLUMETRIC_QUALITY.get() != this.volumetricQuality) {
                BastionConfig.TASK_LIGHT_VOLUMETRIC_QUALITY.set(this.volumetricQuality);
                clientDirty = true;
            }
            if (BastionConfig.NVG_FLIP_SPEED_BASE_MS.get() != this.nvgBaseMs) {
                BastionConfig.NVG_FLIP_SPEED_BASE_MS.set(this.nvgBaseMs);
                clientDirty = true;
            }
            if (BastionConfig.NVG_FLIP_SPEED_AUX_MS.get() != this.nvgAuxMs) {
                BastionConfig.NVG_FLIP_SPEED_AUX_MS.set(this.nvgAuxMs);
                clientDirty = true;
            }
            if (BastionConfig.FLASHBANG_DARK_MODE.get() != this.flashbangDarkMode) {
                BastionConfig.FLASHBANG_DARK_MODE.set(this.flashbangDarkMode);
                clientDirty = true;
            }
            if (BastionConfig.IMMERSIVE_WORKBENCH_CAMERA.get() != this.immersiveWorkbenchCamera) {
                BastionConfig.IMMERSIVE_WORKBENCH_CAMERA.set(this.immersiveWorkbenchCamera);
                clientDirty = true;
            }
            if (BastionConfig.IMMERSIVE_HELMET_INSPECT.get() != this.immersiveHelmetInspect) {
                BastionConfig.IMMERSIVE_HELMET_INSPECT.set(this.immersiveHelmetInspect);
                clientDirty = true;
            }
            if (BastionConfig.IMMERSIVE_ARMOR_INSPECT.get() != this.immersiveArmorInspect) {
                BastionConfig.IMMERSIVE_ARMOR_INSPECT.set(this.immersiveArmorInspect);
                clientDirty = true;
            }
            if (BastionConfig.REALISTIC_VISOR_OVERLAY.get() != this.realisticVisorOverlay) {
                BastionConfig.REALISTIC_VISOR_OVERLAY.set(this.realisticVisorOverlay);
                clientDirty = true;
            }
            if (Double.compare(BastionConfig.TINNITUS_VOLUME_SCALE.get(), this.tinnitusVolumeScale) != 0) {
                BastionConfig.TINNITUS_VOLUME_SCALE.set(this.tinnitusVolumeScale);
                clientDirty = true;
            }
            if (clientDirty) {
                BastionConfig.CLIENT_SPEC.save();
            }
        }

        if (!isCommonLocked() && BastionConfig.SPEC.isLoaded()) {
            boolean commonDirty = false;
            if (BastionConfig.ALLOW_MODULES_ON_BROKEN_HELMET.get() != this.allowBrokenHelmetModules) {
                BastionConfig.ALLOW_MODULES_ON_BROKEN_HELMET.set(this.allowBrokenHelmetModules);
                commonDirty = true;
            }
            if (BastionConfig.BLAST_DESTRUCTION_MODE.get() != this.blastDestructionMode) {
                BastionConfig.BLAST_DESTRUCTION_MODE.set(this.blastDestructionMode);
                commonDirty = true;
            }
            if (BastionConfig.ORDNANCE_TERRAIN_DESTRUCTION.get() != this.ordnanceTerrainDestruction) {
                BastionConfig.ORDNANCE_TERRAIN_DESTRUCTION.set(this.ordnanceTerrainDestruction);
                commonDirty = true;
            }
            if (BastionConfig.ORDNANCE_CRATE_SLOT_LIMIT.get() != this.ordnanceCrateSlotLimit) {
                BastionConfig.ORDNANCE_CRATE_SLOT_LIMIT.set(this.ordnanceCrateSlotLimit);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.EXPLOSIVE_RADIUS_SCALE.get(), this.explosiveRadiusScale) != 0) {
                BastionConfig.EXPLOSIVE_RADIUS_SCALE.set(this.explosiveRadiusScale);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.EXPLOSIVE_DAMAGE_SCALE.get(), this.explosiveDamageScale) != 0) {
                BastionConfig.EXPLOSIVE_DAMAGE_SCALE.set(this.explosiveDamageScale);
                commonDirty = true;
            }
            if (BastionConfig.AIRBURST_ENABLED.get() != this.airburstEnabled) {
                BastionConfig.AIRBURST_ENABLED.set(this.airburstEnabled);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.EXPLOSIVE_KNOCKBACK_SCALE.get(), this.explosiveKnockbackScale) != 0) {
                BastionConfig.EXPLOSIVE_KNOCKBACK_SCALE.set(this.explosiveKnockbackScale);
                commonDirty = true;
            }
            if (BastionConfig.SHOCKWAVE_AFFECTS_ENTITIES.get() != this.shockwaveAffectsEntities) {
                BastionConfig.SHOCKWAVE_AFFECTS_ENTITIES.set(this.shockwaveAffectsEntities);
                commonDirty = true;
            }
            if (BastionConfig.GRENADE_SYMPATHETIC_DETONATION.get() != this.grenadeSympatheticDetonation) {
                BastionConfig.GRENADE_SYMPATHETIC_DETONATION.set(this.grenadeSympatheticDetonation);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.FLASHBANG_RADIUS_SCALE.get(), this.flashbangRadiusScale) != 0) {
                BastionConfig.FLASHBANG_RADIUS_SCALE.set(this.flashbangRadiusScale);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.FLASHBANG_DURATION_SCALE.get(), this.flashbangDurationScale) != 0) {
                BastionConfig.FLASHBANG_DURATION_SCALE.set(this.flashbangDurationScale);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.FLASHBANG_INTENSITY_SCALE.get(), this.flashbangIntensityScale) != 0) {
                BastionConfig.FLASHBANG_INTENSITY_SCALE.set(this.flashbangIntensityScale);
                commonDirty = true;
            }
            if (BastionConfig.FLASHBANG_INDIRECT_BOUNCE.get() != this.flashbangIndirectBounce) {
                BastionConfig.FLASHBANG_INDIRECT_BOUNCE.set(this.flashbangIndirectBounce);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.SMOKE_RADIUS_SCALE.get(), this.smokeRadiusScale) != 0) {
                BastionConfig.SMOKE_RADIUS_SCALE.set(this.smokeRadiusScale);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.SMOKE_DURATION_SCALE.get(), this.smokeDurationScale) != 0) {
                BastionConfig.SMOKE_DURATION_SCALE.set(this.smokeDurationScale);
                commonDirty = true;
            }
            if (BastionConfig.SHOCKWAVE_DISPERSES_SMOKE.get() != this.shockwaveDispersesSmoke) {
                BastionConfig.SHOCKWAVE_DISPERSES_SMOKE.set(this.shockwaveDispersesSmoke);
                commonDirty = true;
            }
            if (BastionConfig.SMOKE_EXTINGUISH_FIRE.get() != this.smokeExtinguishFire) {
                BastionConfig.SMOKE_EXTINGUISH_FIRE.set(this.smokeExtinguishFire);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.TEAR_GAS_DAMAGE_SCALE.get(), this.tearGasDamageScale) != 0) {
                BastionConfig.TEAR_GAS_DAMAGE_SCALE.set(this.tearGasDamageScale);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.FIRE_RADIUS_SCALE.get(), this.fireRadiusScale) != 0) {
                BastionConfig.FIRE_RADIUS_SCALE.set(this.fireRadiusScale);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.FIRE_DAMAGE_SCALE.get(), this.fireDamageScale) != 0) {
                BastionConfig.FIRE_DAMAGE_SCALE.set(this.fireDamageScale);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.GRENADE_FUSE_TIME_SCALE.get(), this.grenadeFuseTimeScale) != 0) {
                BastionConfig.GRENADE_FUSE_TIME_SCALE.set(this.grenadeFuseTimeScale);
                commonDirty = true;
            }
            if (BastionConfig.GRENADE_STACK_MODE.get() != this.grenadeStackMode) {
                BastionConfig.GRENADE_STACK_MODE.set(this.grenadeStackMode);
                commonDirty = true;
            }
            if (BastionConfig.FAST_POUCH_GRENADE_LIMIT.get() != this.fastPouchGrenadeLimit) {
                BastionConfig.FAST_POUCH_GRENADE_LIMIT.set(this.fastPouchGrenadeLimit);
                commonDirty = true;
            }
            if (BastionConfig.LOOT_INJECTION_ENABLED.get() != this.lootInjectionEnabled) {
                BastionConfig.LOOT_INJECTION_ENABLED.set(this.lootInjectionEnabled);
                commonDirty = true;
            }
            if (Double.compare(BastionConfig.LOOT_INJECTION_CHANCE_SCALE.get(), this.lootInjectionChanceScale) != 0) {
                BastionConfig.LOOT_INJECTION_CHANCE_SCALE.set(this.lootInjectionChanceScale);
                commonDirty = true;
            }
            if (commonDirty) {
                BastionConfig.SPEC.save();
            }
        }
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long ms = Util.getMillis();

        // 1. 深空战术背景 + 精细网格 + 扫描线
        g.fill(0, 0, this.width, this.height, COL_BG_DARK);
        drawTacticalGrid(g, ms);

        // 2. 主终端面板 + 中心暗纹准星 + Mil-Spec 四角框
        g.fill(this.panelX, this.panelY, this.panelX + this.panelW, this.panelY + this.panelH, COL_PANEL);
        drawReticleWatermark(g, ms);
        g.renderOutline(this.panelX, this.panelY, this.panelW, this.panelH, COL_BORDER_IDLE);
        drawCornerBrackets(g, this.panelX - 1, this.panelY - 1, this.panelW + 2, this.panelH + 2, 11, COL_CYAN);

        // 3. 顶栏渐层 + 呼吸状态灯 + 信号格
        g.fillGradient(this.panelX + 1, this.panelY + 1, this.panelX + this.panelW - 1, this.panelY + 30, 0xFF0E1B28, 0xFF080E15);
        g.fill(this.panelX + 1, this.panelY + 30, this.panelX + this.panelW - 1, this.panelY + 31, COL_CYAN_DIM);

        boolean pulse = ((ms / 600L) & 1L) == 0L;
        g.fill(this.panelX + 12, this.panelY + 12, this.panelX + 18, this.panelY + 18, pulse ? COL_GREEN : 0xFF15803D);
        g.renderOutline(this.panelX + 11, this.panelY + 11, 8, 8, 0x5522C55E);
        g.drawString(this.font, TacticalUiWidgets.uiText(this.title), this.panelX + 25, this.panelY + 11, COL_TEXT, false);

        Component tag = TacticalUiWidgets.uiText("v0.1.0");
        int tagW = this.font.width(tag);
        int tagX = this.panelX + this.panelW - 14 - tagW;
        g.drawString(this.font, tag, tagX, this.panelY + 11, COL_CYAN, false);
        // 信号格指示灯
        for (int i = 0; i < 4; i++) {
            int bx = tagX - 24 + i * 5;
            int bh = 3 + i * 2;
            g.fill(bx, this.panelY + 19 - bh, bx + 3, this.panelY + 19, i < 3 ? COL_CYAN : (pulse ? COL_CYAN : 0xFF1E3A4C));
        }

        // 4. 分栏标题与小分隔线（位于双标签栏下方）
        int colGap = 14;
        int sidePad = 16;
        int colW = (this.panelW - sidePad * 2 - colGap) / 2;
        int leftX = this.panelX + sidePad;
        int rightX = leftX + colW + colGap;
        Component leftHeader;
        Component rightHeader;
        if (this.activeTab == 0) {
            leftHeader = Component.translatable("gui.tacz_bnb.config.sec.optics");
            rightHeader = Component.translatable("gui.tacz_bnb.config.sec.gear_blast");
        } else if (this.activeTab == 1) {
            leftHeader = Component.translatable("gui.tacz_bnb.config.sec.explosives");
            rightHeader = Component.translatable("gui.tacz_bnb.config.sec.chain_flash");
        } else if (this.activeTab == 2) {
            leftHeader = Component.translatable("gui.tacz_bnb.config.sec.smoke");
            rightHeader = Component.translatable("gui.tacz_bnb.config.sec.fire_throw");
        } else {
            leftHeader = Component.translatable("gui.tacz_bnb.config.sec.survival_switch");
            rightHeader = Component.translatable("gui.tacz_bnb.config.sec.survival_scaling");
        }
        g.drawString(this.font, TacticalUiWidgets.uiText(leftHeader), leftX, this.panelY + 55, COL_AMBER, false);
        g.drawString(this.font, TacticalUiWidgets.uiText(rightHeader), rightX, this.panelY + 55, COL_AMBER, false);

        // 5. 独立遥测提示条（位于卡片下方、操作按钮上方，完全避免遮挡）
        int infoTop = this.panelY + this.panelH - 62;
        int infoBot = this.panelY + this.panelH - 37;
        g.fill(leftX, infoTop, this.panelX + this.panelW - sidePad, infoBot, 0xCC070D14);
        g.renderOutline(leftX, infoTop, this.panelW - sidePad * 2, infoBot - infoTop, 0x4438BDF8);
        g.fill(leftX, infoTop, leftX + 2, infoBot, COL_CYAN);

        String infoText = resolveTelemetryHint();
        Component trimmedInfo = TacticalUiWidgets.trimUiToWidth(this.font, infoText, this.panelW - sidePad * 2 - 14);
        g.drawString(this.font, trimmedInfo, leftX + 8, infoTop + 8, 0xFF94A3B8, false);

        // 6. 底部左侧配置文件路径标签（与右侧按钮同排但左右分离，绝不重叠）
        int btnY = this.panelY + this.panelH - 28;
        g.fill(this.panelX + 1, this.panelY + this.panelH - 33, this.panelX + this.panelW - 1, this.panelY + this.panelH - 32, 0x2638BDF8);
        String sysLabel;
        if (this.activeTab == 0) {
            sysLabel = "config/tacz_bnb-client.toml";
        } else if (this.activeTab == 3) {
            sysLabel = "config/tacz_bnb-common.toml + client.toml";
        } else {
            sysLabel = "config/tacz_bnb-common.toml";
        }
        g.drawString(this.font, TacticalUiWidgets.uiText(sysLabel), leftX, btnY + 6, COL_MUTED, false);

        super.render(g, mouseX, mouseY, partialTick);
    }

    private String resolveTelemetryHint() {
        for (TacticalCardButton card : this.cards) {
            if (card.isHoveredOrFocused()) {
                if (card.hintKey != null && !card.hintKey.isEmpty()) {
                    return Component.translatable(card.hintKey).getString();
                }
                return card.label.getString() + ": " + card.valueSupplier.get().getString();
            }
        }
        if (this.activeTab == 0) {
            return Component.translatable("gui.tacz_bnb.config.monocular_view.hint").getString();
        }
        if (this.activeTab == 1) {
            return Component.translatable("gui.tacz_bnb.config.tab.blast.hint").getString();
        }
        if (this.activeTab == 2) {
            return Component.translatable("gui.tacz_bnb.config.tab.smoke.hint").getString();
        }
        return Component.translatable("gui.tacz_bnb.config.tab.survival.hint").getString();
    }

    private void drawTacticalGrid(GuiGraphics g, long ms) {
        int step = 24;
        for (int x = 0; x < this.width; x += step) {
            g.fill(x, 0, x + 1, this.height, 0x0B38BDF8);
        }
        for (int y = 0; y < this.height; y += step) {
            g.fill(0, y, this.width, y + 1, 0x0B38BDF8);
        }
        int scanY = (int) ((ms / 18L) % Math.max(1, this.height));
        g.fill(0, scanY, this.width, scanY + 2, 0x1838BDF8);
    }

    private void drawReticleWatermark(GuiGraphics g, long ms) {
        int cx = this.panelX + this.panelW / 2;
        int cy = this.panelY + this.panelH / 2 - 6;
        int r1 = 44;
        int r2 = 66;
        // 十字准星水印线
        g.fill(cx - r2, cy, cx - 10, cy + 1, 0x1038BDF8);
        g.fill(cx + 11, cy, cx + r2, cy + 1, 0x1038BDF8);
        g.fill(cx, cy - r1, cx + 1, cy - 10, 0x1038BDF8);
        g.fill(cx, cy + 11, cx + 1, cy + r1, 0x1038BDF8);
        // 方框刻度水印
        g.renderOutline(cx - r1, cy - r1, r1 * 2, r1 * 2, 0x0D38BDF8);
        int pulseOff = (int) ((ms / 40L) % 6);
        g.renderOutline(cx - r2 + pulseOff, cy - r1 + pulseOff, (r2 - pulseOff) * 2, (r1 - pulseOff) * 2, 0x0838BDF8);
    }

    private static void drawCornerBrackets(GuiGraphics g, int x, int y, int w, int h, int len, int color) {
        g.fill(x, y, x + len, y + 2, color);
        g.fill(x, y, x + 2, y + len, color);
        g.fill(x + w - len, y, x + w, y + 2, color);
        g.fill(x + w - 2, y, x + w, y + len, color);
        g.fill(x, y + h - 2, x + len, y + h, color);
        g.fill(x, y + h - len, x + 2, y + h, color);
        g.fill(x + w - len, y + h - 2, x + w, y + h, color);
        g.fill(x + w - 2, y + h - len, x + w, y + h, color);
    }

    private final class TacticalTabButton extends AbstractButton {
        private final int tabIndex;

        TacticalTabButton(int x, int y, int w, int h, Component message, int tabIndex) {
            super(x, y, w, h, message);
            this.tabIndex = tabIndex;
        }

        @Override
        public void playDownSound(SoundManager handler) {
            if (BastionConfigScreen.this.activeTab != this.tabIndex) {
                TacticalUiSounds.playButtonClick(handler, 1.12F);
            }
        }

        @Override
        public void onPress() {
            if (BastionConfigScreen.this.activeTab != this.tabIndex) {
                BastionConfigScreen.this.activeTab = this.tabIndex;
                BastionConfigScreen.this.rebuildWidgets();
            }
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean selected = BastionConfigScreen.this.activeTab == this.tabIndex;
            boolean hovered = this.isHoveredOrFocused();
            int x0 = this.getX();
            int y0 = this.getY();
            int bg = selected ? 0xFF102436 : (hovered ? 0xFF111C28 : 0xFF0A1018);
            int border = selected ? COL_CYAN : (hovered ? 0xFF2B4C66 : COL_BORDER_IDLE);

            g.fill(x0, y0, x0 + this.width, y0 + this.height, bg);
            g.renderOutline(x0, y0, this.width, this.height, border);
            if (selected) {
                g.fill(x0, y0 + this.height - 2, x0 + this.width, y0 + this.height, COL_CYAN);
                g.fill(x0, y0, x0 + 3, y0 + this.height, COL_AMBER);
            }
            int textCol = selected ? 0xFFFFFFFF : (hovered ? COL_TEXT : COL_MUTED);
            g.drawCenteredString(BastionConfigScreen.this.font, TacticalUiWidgets.uiText(this.getMessage()),
                    x0 + this.width / 2, y0 + (this.height - 8) / 2, textCol);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }

    private final class TacticalCardButton extends AbstractButton {
        private final Component label;
        private final Supplier<Component> valueSupplier;
        private final Supplier<Integer> accentSupplier;
        private final Runnable onPressAction;
        private final String hintKey;

        TacticalCardButton(
                int x, int y, int w, int h,
                Component label,
                Supplier<Component> valueSupplier,
                Supplier<Integer> accentSupplier,
                Runnable onPressAction,
                String hintKey
        ) {
            super(x, y, w, h, label);
            this.label = label;
            this.valueSupplier = valueSupplier;
            this.accentSupplier = accentSupplier;
            this.onPressAction = onPressAction;
            this.hintKey = hintKey;
        }

        @Override
        public void playDownSound(SoundManager handler) {
            if (this.active) {
                TacticalUiSounds.playButtonToggle(handler, 1.02F);
            }
        }

        @Override
        public void onPress() {
            if (!this.active) {
                return;
            }
            this.onPressAction.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean locked = !this.active;
            boolean hovered = this.active && this.isHoveredOrFocused();
            int accent = locked ? COL_MUTED : this.accentSupplier.get();
            int x0 = this.getX();
            int y0 = this.getY();

            g.fill(x0, y0, x0 + this.width, y0 + this.height, locked ? 0x990A1017 : (hovered ? COL_CARD_HOVER : COL_CARD_IDLE));
            // 顶部微光边线
            g.fill(x0 + 1, y0 + 1, x0 + this.width - 1, y0 + 2, locked ? 0x08FFFFFF : (hovered ? 0x2838BDF8 : 0x10FFFFFF));
            g.renderOutline(x0, y0, this.width, this.height, locked ? 0xFF162230 : (hovered ? COL_CYAN : COL_BORDER_IDLE));
            // 左侧状态竖条与悬停微光
            if (hovered) {
                g.fillGradient(x0 + 3, y0 + 1, x0 + 28, y0 + this.height - 1, (accent & 0x00FFFFFF) | 0x33000000, 0x00000000);
            }
            g.fill(x0, y0, x0 + 3, y0 + this.height, accent);

            Component val = TacticalUiWidgets.uiText(this.valueSupplier.get());
            int valW = BastionConfigScreen.this.font.width(val);
            int badgeW = valW + 10;
            int badgeX = x0 + this.width - badgeW - 6;
            int padY = this.height >= 24 ? 4 : 2;
            int badgeY = y0 + padY;
            int badgeH = Math.max(12, this.height - padY * 2);

            g.fill(badgeX, badgeY, badgeX + badgeW, badgeY + badgeH, 0xFF080E15);
            g.renderOutline(badgeX, badgeY, badgeW, badgeH, (accent & 0x00FFFFFF) | (locked ? 0x55000000 : 0x99000000));
            g.drawString(BastionConfigScreen.this.font, val, badgeX + 5, y0 + (this.height - 8) / 2, accent, false);

            int maxLabelW = Math.max(24, badgeX - (x0 + 10));
            Component trimmed = TacticalUiWidgets.trimUiToWidth(BastionConfigScreen.this.font, this.label, maxLabelW);
            g.drawString(BastionConfigScreen.this.font, trimmed, x0 + 8, y0 + (this.height - 8) / 2,
                    locked ? COL_MUTED : (hovered ? 0xFFFFFFFF : COL_TEXT), false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }

    private final class TacticalActionButton extends AbstractButton {
        private final boolean primary;
        private final Runnable onPressAction;

        TacticalActionButton(int x, int y, int w, int h, Component message, boolean primary, Runnable onPressAction) {
            super(x, y, w, h, message);
            this.primary = primary;
            this.onPressAction = onPressAction;
        }

        @Override
        public void playDownSound(SoundManager handler) {
            if (!this.active) {
                return;
            }
            if (this.primary) {
                TacticalUiSounds.playButtonConfirm(handler);
            } else {
                TacticalUiSounds.playButtonClick(handler, 0.92F);
            }
        }

        @Override
        public void onPress() {
            if (!this.active) {
                return;
            }
            this.onPressAction.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean locked = !this.active;
            boolean hovered = this.active && this.isHoveredOrFocused();
            int x0 = this.getX();
            int y0 = this.getY();
            int bgTop = locked ? 0xFF0D141C : (this.primary
                    ? (hovered ? 0xFF0284C7 : 0xFF0369A1)
                    : (hovered ? 0xFF283545 : 0xFF141E29));
            int bgBot = locked ? 0xFF090E14 : (this.primary
                    ? (hovered ? 0xFF0369A1 : 0xFF0C4A6E)
                    : (hovered ? 0xFF1A2532 : 0xFF0E151E));
            int border = locked ? 0xFF182634 : (this.primary ? COL_CYAN : (hovered ? COL_AMBER : COL_BORDER_IDLE));

            g.fillGradient(x0, y0, x0 + this.width, y0 + this.height, bgTop, bgBot);
            g.renderOutline(x0, y0, this.width, this.height, border);
            if (this.primary && !locked) {
                g.fill(x0, y0, x0 + 4, y0 + 2, COL_CYAN);
                g.fill(x0 + this.width - 4, y0 + this.height - 2, x0 + this.width, y0 + this.height, COL_CYAN);
            }
            g.drawCenteredString(BastionConfigScreen.this.font, TacticalUiWidgets.uiText(this.getMessage()),
                    x0 + this.width / 2, y0 + (this.height - 8) / 2, locked ? COL_MUTED : 0xFFFFFFFF);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }
}
