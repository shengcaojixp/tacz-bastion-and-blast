package com.taczbastion.client.renderer;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.taczbastion.TaczBastionMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.HttpTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 玩家皮肤头盔遮罩纹理缓存：
 * 仅清除标准 64x64（及高清等比）皮肤第二层 hat 中被头盔与外挂配件覆盖的区域，
 * 按（原始皮肤 + 遮罩位掩码）缓存动态纹理，避免逐帧分配纹理。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class PlayerSkinMaskCache {
    public static final int FLAG_SIDE_EARS = 1;
    public static final int FLAG_UPPER_EYE = 2;
    public static final int FLAG_LOWER_MANDIBLE = 4;
    public static final int FLAG_STANDALONE_GASMASK_FACE = 8;

    private static final int MAX_CACHE_ENTRIES = 128;
    private static final long HTTP_RETRY_UNSUPPORTED_MS = 2000L;
    private static final long HTTP_RECHECK_DELAY_MS = 3000L;

    private record CacheKey(ResourceLocation skin, int maskFlags) {
    }

    private static final Map<CacheKey, ResourceLocation> MASKED_CACHE = new LinkedHashMap<>(128, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CacheKey, ResourceLocation> eldest) {
            if (size() > MAX_CACHE_ENTRIES) {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.getTextureManager() != null) {
                    mc.getTextureManager().release(eldest.getValue());
                }
                return true;
            }
            return false;
        }
    };
    private static final Map<ResourceLocation, Long> UNSUPPORTED_SKINS = new HashMap<>();
    private static final Map<CacheKey, Long> PENDING_HTTP_RECHECK = new HashMap<>();
    private static final Set<CacheKey> HTTP_RECHECKED = new HashSet<>();

    private PlayerSkinMaskCache() {
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            clear();
        }
    }

    public static void clear() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getTextureManager() != null) {
            for (ResourceLocation maskedLoc : MASKED_CACHE.values()) {
                mc.getTextureManager().release(maskedLoc);
            }
        }
        MASKED_CACHE.clear();
        UNSUPPORTED_SKINS.clear();
        PENDING_HTTP_RECHECK.clear();
        HTTP_RECHECKED.clear();
    }

    public static ResourceLocation getOrCreateMaskedSkin(ResourceLocation originalSkin) {
        return getOrCreateMaskedSkin(originalSkin, 0);
    }

    public static ResourceLocation getOrCreateMaskedSkin(ResourceLocation originalSkin, int maskFlags) {
        if (originalSkin == null) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();

        Long unsupportedUntil = UNSUPPORTED_SKINS.get(originalSkin);
        if (unsupportedUntil != null) {
            if (unsupportedUntil == Long.MAX_VALUE || now < unsupportedUntil) {
                return originalSkin;
            }
            UNSUPPORTED_SKINS.remove(originalSkin);
        }

        CacheKey key = new CacheKey(originalSkin, maskFlags);
        ResourceLocation cached = MASKED_CACHE.get(key);
        if (cached != null) {
            Long recheckAt = PENDING_HTTP_RECHECK.get(key);
            if (recheckAt != null && now >= recheckAt) {
                PENDING_HTTP_RECHECK.remove(key);
                HTTP_RECHECKED.add(key);
                MASKED_CACHE.remove(key);
                if (mc.getTextureManager() != null) {
                    mc.getTextureManager().release(cached);
                }
            } else {
                return cached;
            }
        }

        AbstractTexture tex = mc.getTextureManager().getTexture(originalSkin, null);
        if (tex == null) {
            return originalSkin;
        }

        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        int prevBinding2D = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        NativeImage img = null;
        boolean ownershipTransferred = false;
        try {
            tex.bind();
            int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            if (width < 64 || height < 64 || width != height || (width % 64) != 0) {
                if (UNSUPPORTED_SKINS.size() > 512) {
                    UNSUPPORTED_SKINS.clear();
                }
                long retryAt = (tex instanceof HttpTexture) ? (now + HTTP_RETRY_UNSUPPORTED_MS) : Long.MAX_VALUE;
                UNSUPPORTED_SKINS.put(originalSkin, retryAt);
                return originalSkin;
            }

            img = new NativeImage(width, height, false);
            img.downloadTexture(0, false);

            int scale = width / 64;
            if ((maskFlags & FLAG_STANDALONE_GASMASK_FACE) != 0) {
                // 独立绑带式防毒面具（M40 / S10 / MF-11B）：仅清除正面下半脸（眼部至下巴，Y=0..5）的 hat 外层，
                // 完整保留头顶、后脑、双侧头发及前额上方 3px 刘海。
                clearUvRect(img, 40, 11, 8, 5, scale);
            } else {
                // Hat 顶面 (40,0) -> (48,8)
                clearUvRect(img, 40, 0, 8, 8, scale);
                // Hat 底面 (48,0) -> (56,8)
                clearUvRect(img, 48, 0, 8, 8, scale);
                // Hat 背面 (56,8) -> (64,16)
                clearUvRect(img, 56, 8, 8, 8, scale);
                // Hat 右侧：上半 6px + 后半耳后全高（保留前下方 2px 侧发）
                clearUvRect(img, 32, 8, 8, 6, scale);
                clearUvRect(img, 32, 8, 4, 8, scale);
                // Hat 左侧：上半 6px + 后半耳后全高（保留前下方 2px 侧发）
                clearUvRect(img, 48, 8, 8, 6, scale);
                clearUvRect(img, 52, 8, 4, 8, scale);
                // Hat 正面上沿 3px 额顶/帽檐区 (40,8) -> (48,11)（保留下方 5px 正面立体刘海）
                clearUvRect(img, 40, 8, 8, 3, scale);

                if ((maskFlags & FLAG_SIDE_EARS) != 0) {
                    clearUvRect(img, 32, 8, 8, 8, scale);
                    clearUvRect(img, 48, 8, 8, 8, scale);
                }
                if ((maskFlags & FLAG_UPPER_EYE) != 0) {
                    clearUvRect(img, 40, 8, 8, 6, scale);
                }
                if ((maskFlags & FLAG_LOWER_MANDIBLE) != 0) {
                    clearUvRect(img, 40, 12, 8, 4, scale);
                    clearUvRect(img, 32, 12, 8, 4, scale);
                    clearUvRect(img, 48, 12, 8, 4, scale);
                }
            }

            DynamicTexture dynamicTex = new DynamicTexture(img);
            ownershipTransferred = true;
            ResourceLocation maskedLoc = mc.getTextureManager().register("tacz_bnb_masked_skin", dynamicTex);
            MASKED_CACHE.put(key, maskedLoc);
            if (tex instanceof HttpTexture && !HTTP_RECHECKED.contains(key)) {
                PENDING_HTTP_RECHECK.putIfAbsent(key, now + HTTP_RECHECK_DELAY_MS);
            }
            return maskedLoc;
        } finally {
            if (img != null && !ownershipTransferred) {
                img.close();
            }
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(prevBinding2D);
            GlStateManager._activeTexture(prevActiveTex);
        }
    }

    private static void clearUvRect(NativeImage img, int u, int v, int w, int h, int scale) {
        int x0 = u * scale;
        int y0 = v * scale;
        int x1 = (u + w) * scale;
        int y1 = (v + h) * scale;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                img.setPixelRGBA(x, y, 0);
            }
        }
    }
}
