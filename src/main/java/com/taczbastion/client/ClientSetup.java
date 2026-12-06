package com.taczbastion.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.blast.BlastBlocks;
import com.taczbastion.blast.BlastEntities;
import com.taczbastion.client.blast.IncendiaryPoolRenderer;
import com.taczbastion.client.blast.OrdnanceCrateBlockEntityRenderer;
import com.taczbastion.client.blast.PlacedExplosiveRenderer;
import com.taczbastion.client.blast.SmokeCloudRenderer;
import com.taczbastion.client.blast.ThrownGrenadeRenderer;
import com.taczbastion.client.blast.TripwireRenderer;
import com.taczbastion.client.model.BallisticDummyModel;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.client.renderer.BallisticDummyRenderer;
import com.taczbastion.client.renderer.TacticalVanillaArmorLayer;
import com.taczbastion.client.renderer.TacticalWorkbenchBlockEntityRenderer;
import com.taczbastion.client.screen.BastionConfigScreen;
import com.taczbastion.client.screen.ChestRigScreen;
import com.taczbastion.client.screen.HelmetScreen;
import com.taczbastion.client.screen.OrdnanceCrateScreen;
import com.taczbastion.client.screen.PlateCarrierScreen;
import com.taczbastion.client.screen.TacticalWorkbenchScreen;
import com.taczbastion.compat.CuriosClientCompat;
import com.taczbastion.compat.CuriosCompat;
import com.taczbastion.registry.ModBlocks;
import com.taczbastion.registry.ModEntities;
import com.taczbastion.registry.ModMenus;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.io.IOException;

/**
 * 客户端初始化：绑定菜单界面、实体模型层与渲染器
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {
    }

    public static void registerConfigScreen(net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext context) {
        context.registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new BastionConfigScreen(parent))
        );
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            MenuScreens.register(ModMenus.PLATE_CARRIER.get(), PlateCarrierScreen::new);
            MenuScreens.register(ModMenus.CHEST_RIG.get(), ChestRigScreen::new);
            MenuScreens.register(ModMenus.HELMET.get(), HelmetScreen::new);
            MenuScreens.register(ModMenus.ORDNANCE_CRATE.get(), OrdnanceCrateScreen::new);
            MenuScreens.register(ModMenus.WORKBENCH.get(), TacticalWorkbenchScreen::new);
            if (CuriosCompat.isLoaded()) {
                CuriosClientCompat.ensureRenderersLoaded();
            }
        });
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new TacticalVanillaArmorLayer(playerRenderer));
            }
        }
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.BALLISTIC_DUMMY.get(), BallisticDummyRenderer::new);
        event.registerEntityRenderer(BlastEntities.THROWN_GRENADE.get(), ThrownGrenadeRenderer::new);
        event.registerEntityRenderer(BlastEntities.SMOKE_CLOUD.get(), SmokeCloudRenderer::new);
        event.registerEntityRenderer(BlastEntities.INCENDIARY_POOL.get(), IncendiaryPoolRenderer::new);
        event.registerEntityRenderer(BlastEntities.PLACED_EXPLOSIVE.get(), PlacedExplosiveRenderer::new);
        event.registerEntityRenderer(BlastEntities.TRIPWIRE_TRAP.get(), TripwireRenderer::new);
        event.registerBlockEntityRenderer(BlastBlocks.ORDNANCE_CRATE_BE.get(), OrdnanceCrateBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(ModBlocks.TACTICAL_WORKBENCH_BE.get(), TacticalWorkbenchBlockEntityRenderer::new);

        // 必须在 EntityRenderersEvent.AddLayers（Curios 在此调用 CuriosRendererRegistry.load()）之前完成注册
        if (CuriosCompat.isLoaded()) {
            CuriosClientCompat.registerCurioRenderers();
        }
    }

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(
                new ShaderInstance(
                        event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "task_light_spotlight"),
                        DefaultVertexFormat.POSITION_TEX
                ),
                TaskLightSpotlightRenderer::setShader
        );
        event.registerShader(
                new ShaderInstance(
                        event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "nvg_phosphor"),
                        DefaultVertexFormat.POSITION_TEX
                ),
                NvgPhosphorRenderer::setShader
        );
        event.registerShader(
                new ShaderInstance(
                        event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "envg_thermal_mask"),
                        DefaultVertexFormat.POSITION_COLOR_TEX
                ),
                EnvgThermalRenderer::setShader
        );
    }

    @SubscribeEvent
    public static void onRegisterLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(BallisticDummyModel.LAYER_LOCATION, BallisticDummyModel::createBodyLayer);
    }

    @SubscribeEvent
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        // 允许按 F3+T 热重载所有 Bedrock 3D 模型与贴图
        event.registerReloadListener(BedrockModelManager.INSTANCE);
    }
}
