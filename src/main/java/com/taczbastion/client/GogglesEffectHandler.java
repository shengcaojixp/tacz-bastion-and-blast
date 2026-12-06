package com.taczbastion.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import com.taczbastion.BastionConfig;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 战术防风护目镜客户端视觉效果处理器（仅在下拉护眼工作态生效）：
 * - 水下 / 细雪暴风雪清澈视野（推远近距浓雾，水下视距大幅提升）；
 * - 第一人称屏幕极外缘提供轻微风镜镜框暗影提示，不影响中央瞄准视野。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class GogglesEffectHandler {
    private static final ResourceLocation TEX_VISOR_CRACK = ResourceLocation.fromNamespaceAndPath(
            TaczBastionMod.MODID, "textures/gui/visor_bullet_crack.png");
    private static final ResourceLocation TEX_VISOR_POLY = ResourceLocation.fromNamespaceAndPath(
            TaczBastionMod.MODID, "textures/gui/visor_polycarbonate.png");
    private static final java.util.Map<String, ResourceLocation> VISOR_TEX_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<ResourceLocation> FILTERED_VISOR_TEXTURES = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static boolean crackFilterApplied = false;

    private GogglesEffectHandler() {
    }

    public static void resetFilterFlags() {
        FILTERED_VISOR_TEXTURES.clear();
        crackFilterApplied = false;
    }

    public static boolean isLocalGogglesPhysicallyDown() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) {
            return false;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem th) || !th.supportsRailModules()) {
            return false;
        }
        return HelmetStorage.isGogglesDown(helmet);
    }

    public static boolean isLocalGogglesDown() {
        if (!isLocalGogglesPhysicallyDown()) {
            return false;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        return HelmetStorage.areElectronicsUsable(ArmorSlotHelper.getEquippedHelmet(player));
    }

    public static boolean isLocalVisorPhysicallyDown() {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem th)) {
            return false;
        }
        if (th.isStandaloneGasMask()) {
            return true;
        }
        if (!th.supportsVisor()) {
            return false;
        }
        return HelmetStorage.isVisorDown(helmet);
    }

    private static boolean hasClearEyeShieldDown() {
        if (isLocalGogglesPhysicallyDown()) {
            return true;
        }
        if (!isLocalVisorPhysicallyDown()) {
            return false;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        com.taczbastion.item.HelmetModuleSpec spec = com.taczbastion.item.HelmetModuleSpec.of(
                HelmetStorage.getModule(helmet, HelmetStorage.SLOT_VISOR));
        return spec != null && spec.visorCoverage() == com.taczbastion.item.HelmetModuleSpec.VisorCoverage.UPPER_EYE;
    }

    /**
     * 计算玩家当前眼部护具对闪光弹致盲强度与持续时间的衰减比例（0.0=无防护，最高 0.62）。
     * 下拉战术风镜、全脸面罩（FULL_FACE）与上眼盾（UPPER_EYE）提供有效防护，下颌护甲（LOWER_MANDIBLE）不护眼返回 0。
     */
    public static float getPlayerFlashProtection(Player player) {
        if (player == null) {
            return 0.0F;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem th)) {
            return 0.0F;
        }
        boolean gogglesDown = (player == Minecraft.getInstance().player)
                ? isLocalGogglesPhysicallyDown()
                : (th.supportsRailModules() && HelmetStorage.isGogglesDown(helmet));
        float gogglesProt = gogglesDown ? 0.45F : 0.0F;

        float visorProt = 0.0F;
        com.taczbastion.item.HelmetModuleSpec.VisorCoverage coverage = resolveActiveVisorCoverage(helmet, th);
        if (coverage == com.taczbastion.item.HelmetModuleSpec.VisorCoverage.FULL_FACE) {
            visorProt = 0.48F;
        } else if (coverage == com.taczbastion.item.HelmetModuleSpec.VisorCoverage.UPPER_EYE) {
            visorProt = 0.38F;
        }
        if (gogglesProt > 0.0F && visorProt > 0.0F) {
            return Math.min(0.62F, Math.max(gogglesProt, visorProt) + 0.10F);
        }
        return Math.max(gogglesProt, visorProt);
    }

    public static boolean hasActiveGasMask(@org.jetbrains.annotations.Nullable net.minecraft.world.entity.LivingEntity entity) {
        return HelmetStorage.hasActiveGasMask(entity);
    }

    /**
     * 计算玩家当前眼部护具对催泪瓦斯（CS）及刺激性气雾的防护比例（0.0=无防护，佩戴防毒面具=1.0 完全免疫，普通风镜/面罩最高 0.95）。
     * 下拉战术风镜、全脸面罩（FULL_FACE）与上眼盾（UPPER_EYE）显著抑制催泪效果，下颌护甲（LOWER_MANDIBLE）返回 0。
     */
    public static float getPlayerTearGasProtection(Player player) {
        if (player == null) {
            return 0.0F;
        }
        if (HelmetStorage.hasActiveGasMask(player)) {
            return 1.0F;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem th)) {
            return 0.0F;
        }
        boolean gogglesDown = (player == Minecraft.getInstance().player)
                ? isLocalGogglesPhysicallyDown()
                : (th.supportsRailModules() && HelmetStorage.isGogglesDown(helmet));
        float gogglesProt = gogglesDown ? 0.78F : 0.0F;

        float visorProt = 0.0F;
        com.taczbastion.item.HelmetModuleSpec.VisorCoverage coverage = resolveActiveVisorCoverage(helmet, th);
        if (coverage == com.taczbastion.item.HelmetModuleSpec.VisorCoverage.FULL_FACE) {
            visorProt = 0.85F;
        } else if (coverage == com.taczbastion.item.HelmetModuleSpec.VisorCoverage.UPPER_EYE) {
            visorProt = 0.65F;
        }
        if (gogglesProt > 0.0F && visorProt > 0.0F) {
            return Math.min(0.95F, Math.max(gogglesProt, visorProt) + 0.10F);
        }
        return Math.max(gogglesProt, visorProt);
    }

    private static com.taczbastion.item.HelmetModuleSpec.VisorCoverage resolveActiveVisorCoverage(
            ItemStack helmet, TacticalHelmetItem th) {
        if (th.isStandaloneGasMask()) {
            return com.taczbastion.item.HelmetModuleSpec.VisorCoverage.FULL_FACE;
        }
        if (!th.supportsVisor() || !HelmetStorage.hasVisor(helmet) || !HelmetStorage.isVisorDown(helmet)) {
            return com.taczbastion.item.HelmetModuleSpec.VisorCoverage.NONE;
        }
        ItemStack visorStack = HelmetStorage.getModule(helmet, HelmetStorage.SLOT_VISOR);
        com.taczbastion.item.HelmetModuleSpec spec = com.taczbastion.item.HelmetModuleSpec.of(visorStack);
        if (spec != null) {
            return spec.visorCoverage();
        }
        return th.hasBuiltInVisor()
                ? com.taczbastion.item.HelmetModuleSpec.VisorCoverage.FULL_FACE
                : com.taczbastion.item.HelmetModuleSpec.VisorCoverage.NONE;
    }

    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (!hasClearEyeShieldDown()) {
            return;
        }
        FogType type = event.getCamera().getFluidInCamera();
        if (type == FogType.WATER) {
            event.setNearPlaneDistance(Math.max(event.getNearPlaneDistance(), 12.0F));
            event.setFarPlaneDistance(Math.max(event.getFarPlaneDistance(), 48.0F));
            event.setCanceled(true);
        } else if (type == FogType.POWDER_SNOW) {
            event.setNearPlaneDistance(Math.max(event.getNearPlaneDistance(), 6.0F));
            event.setFarPlaneDistance(Math.max(event.getFarPlaneDistance(), 24.0F));
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() != VanillaGuiOverlay.VIGNETTE.type()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.getCameraType().isFirstPerson() || mc.options.hideGui) {
            return;
        }
        boolean gogglesDown = isLocalGogglesPhysicallyDown();
        boolean visorDown = isLocalVisorPhysicallyDown();
        if (!gogglesDown && !visorDown) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        int w = event.getWindow().getGuiScaledWidth();
        int h = event.getWindow().getGuiScaledHeight();
        if (gogglesDown) {
            // 极轻微的上下风镜边缘暗影，提示处于下拉护眼态，绝不遮挡中心视野
            g.fillGradient(0, 0, w, 14, 0x3C080E16, 0x00080E16);
            g.fillGradient(0, h - 14, w, h, 0x00080E16, 0x3C080E16);
        }
        if (visorDown) {
            ItemStack helmet = mc.player != null ? ArmorSlotHelper.getEquippedHelmet(mc.player) : ItemStack.EMPTY;
            renderVisorOverlay(g, w, h, helmet);
        }
    }

    private static void renderVisorOverlay(GuiGraphics g, int w, int h, ItemStack helmet) {
        if (!helmet.isEmpty()) {
            renderVisorBulletCracks(g, w, h, helmet);
        }
        String modelKey = helmet.getItem() instanceof TacticalHelmetItem th ? th.getModelKey() : "";
        boolean realistic = BastionConfig.REALISTIC_VISOR_OVERLAY.get();
        ResourceLocation tex = TEX_VISOR_POLY;
        if (realistic) {
            com.taczbastion.item.HelmetModuleSpec visorSpec = com.taczbastion.item.HelmetModuleSpec.of(
                    HelmetStorage.getModule(helmet, HelmetStorage.SLOT_VISOR));
            String texPath = com.taczbastion.item.HelmetModuleSpec.resolveVisorHud(visorSpec, modelKey).texturePath();
            tex = VISOR_TEX_CACHE.computeIfAbsent(texPath,
                    p -> ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, p));
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        if (FILTERED_VISOR_TEXTURES.add(tex)) {
            Minecraft.getInstance().getTextureManager().getTexture(tex).setFilter(true, false);
        }
        g.blit(tex, 0, 0, w, h, 0.0F, 0.0F, 960, 540, 960, 540);
    }

    private static void renderVisorBulletCracks(GuiGraphics g, int w, int h, ItemStack helmet) {
        String modelKey = helmet.getItem() instanceof TacticalHelmetItem th ? th.getModelKey() : "";
        // Maska-1Sch 与纯下颚护甲无眼部防弹玻璃，不生成玻璃碎裂贴图（直接从 HelmetModuleSpec.VisorHudProfile 读取）
        com.taczbastion.item.HelmetModuleSpec visorSpec = com.taczbastion.item.HelmetModuleSpec.of(
                HelmetStorage.getModule(helmet, HelmetStorage.SLOT_VISOR));
        com.taczbastion.item.HelmetModuleSpec.VisorHudProfile hudProfile =
                com.taczbastion.item.HelmetModuleSpec.resolveVisorHud(visorSpec, modelKey);
        if (!hudProfile.hasBallisticGlass()) {
            return;
        }
        int[] decals = PlateCarrierStorage.getHitDecals(helmet);
        if (decals == null || decals.length == 0) {
            return;
        }
        boolean isWindowedTitanium = hudProfile.windowedTitanium();
        // Altyn / K6-3 只有中间横向观察窗是防弹玻璃（y≈2.4~4.0px）；打在下颌/额头钛板上不显示玻璃裂纹
        float minY = isWindowedTitanium ? 0.30F : 0.04F;
        float maxY = isWindowedTitanium ? 0.50F : 0.60F;
        float minX = isWindowedTitanium ? 0.18F : 0.10F;
        float maxX = isWindowedTitanium ? 0.82F : 0.90F;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (!crackFilterApplied) {
            Minecraft.getInstance().getTextureManager().getTexture(TEX_VISOR_CRACK).setFilter(false, false);
            crackFilterApplied = true;
        }
        int size = Math.max(32, Math.round(Math.min(w, h) * 0.13F));
        int half = size / 2;
        int rendered = 0;
        for (int i = decals.length - 1; i >= 0 && rendered < 6; i--) {
            int packed = decals[i];
            if (!PlateCarrierStorage.isDecalFront(packed)) {
                continue;
            }
            float normY = PlateCarrierStorage.getDecalNormY(packed);
            float normX = PlateCarrierStorage.getDecalNormX(packed);
            if (normY < minY || normY > maxY || normX < minX || normX > maxX) {
                continue;
            }
            float uNorm = (normX - minX) / (maxX - minX);
            float vNorm = (normY - minY) / (maxY - minY);
            float sx = w * (0.12F + uNorm * 0.76F);
            float sy = isWindowedTitanium
                    ? h * (0.72F - vNorm * 0.44F)
                    : h * (0.82F - vNorm * 0.66F);

            // 准星中心保护：越靠近中心准星越淡（最低 0.12），外围最高 0.42，绝不遮挡瞄准
            float dx = (sx - w * 0.5F) / Math.max(1.0F, w * 0.35F);
            float dy = (sy - h * 0.5F) / Math.max(1.0F, h * 0.35F);
            float distNorm = (float) Math.sqrt(dx * dx + dy * dy);
            float t = Math.max(0.0F, Math.min(1.0F, (distNorm - 0.22F) / 0.65F));
            float alpha = 0.12F + t * 0.30F;

            int variant = (i ^ (packed & 0xFF)) & 3;
            float u = (variant % 2) * 16.0F;
            float v = (variant / 2) * 16.0F;

            g.pose().pushPose();
            g.pose().translate(sx, sy, 0.0F);
            g.pose().mulPose(Axis.ZP.rotationDegrees(PlateCarrierStorage.getDecalRotDeg(packed)));
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
            g.blit(TEX_VISOR_CRACK, -half, -half, size, size, u, v, 16, 16, 32, 32);
            g.pose().popPose();
            rendered++;
        }
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }
}
