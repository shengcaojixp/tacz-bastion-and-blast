package com.taczbastion.client.model;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.GsonUtil;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.BedrockModelPOJO;
import com.taczbastion.TaczBastionMod;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.Nullable;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 客户端 Bedrock 3D 模型与贴图管理器：
 * 从 assets/tacz_bnb/models/bedrock/*.geo.json 读取精细 3D 模型并缓存，
 * 支持物品栏/手持 3D 渲染以及人偶靶子穿戴渲染共用同一套高精度模型。
 */
public final class BedrockModelManager implements ResourceManagerReloadListener {
    public static final BedrockModelManager INSTANCE = new BedrockModelManager();

    private final Map<String, BedrockModelPOJO> pojoCache = new HashMap<>();
    private final Map<String, BedrockModel> sharedModelCache = new HashMap<>();
    private final Map<String, ResourceLocation> textureCache = new HashMap<>();

    private BedrockModelManager() {
    }

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        pojoCache.clear();
        sharedModelCache.clear();
        textureCache.clear();
        com.taczbastion.client.renderer.PlayerSkinMaskCache.clear();
        com.taczbastion.client.renderer.HelmetSurfaceSnapper.clearCache();
        com.taczbastion.client.GogglesEffectHandler.resetFilterFlags();
        com.taczbastion.client.NvgClientHandler.resetFilterFlags();
        com.taczbastion.client.blast.BlastClientEffects.resetFilterFlags();
        com.taczbastion.client.blast.SmokeCloudRenderer.resetFilterFlags();
        com.taczbastion.client.blast.ShockwaveRenderer.resetFilterFlags();
    }

    /**
     * 获取共享的静态 BedrockModel（适用于物品与静态装备覆盖层渲染）
     */
    @Nullable
    public BedrockModel getSharedModel(String key) {
        return sharedModelCache.computeIfAbsent(key, this::createFreshModel);
    }

    /**
     * 创建一个新的独立 BedrockModel 实例（适用于带有骨骼动画的实体）
     */
    @Nullable
    public BedrockModel createFreshModel(String key) {
        BedrockModelPOJO pojo = getOrLoadPojo(key);
        return pojo == null ? null : new BedrockModel(pojo);
    }

    /**
     * 获取模型对应的纹理 ResourceLocation
     */
    public ResourceLocation getTexture(String key) {
        return textureCache.computeIfAbsent(key,
                k -> ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "textures/model/" + k + ".png"));
    }

    @Nullable
    private BedrockModelPOJO getOrLoadPojo(String key) {
        BedrockModelPOJO cached = pojoCache.get(key);
        if (cached != null) {
            return cached;
        }
        ResourceLocation geoLoc = ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "models/bedrock/" + key + ".geo.json");
        ResourceManager rm = Minecraft.getInstance().getResourceManager();
        Optional<Resource> resOpt = rm.getResource(geoLoc);
        if (resOpt.isEmpty()) {
            TaczBastionMod.LOGGER.error("Missing Bedrock model resource: {}", geoLoc);
            return null;
        }
        try (Reader reader = new InputStreamReader(resOpt.get().open(), StandardCharsets.UTF_8)) {
            BedrockModelPOJO pojo = GsonUtil.CLIENT_GSON.fromJson(reader, BedrockModelPOJO.class);
            if (pojo != null) {
                pojoCache.put(key, pojo);
            }
            return pojo;
        } catch (Exception e) {
            TaczBastionMod.LOGGER.error("Failed to load Bedrock model: {}", geoLoc, e);
            return null;
        }
    }
}
