package com.taczbastion.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端缓存每个在线玩家（含自身）的战术护甲显隐开关，默认开启
 */
public final class ClientVisibilityCache {
    private static final Map<Integer, Boolean> VISIBILITY_BY_ENTITY = new ConcurrentHashMap<>();

    private ClientVisibilityCache() {
    }

    public static boolean isVisible(int entityId) {
        return VISIBILITY_BY_ENTITY.getOrDefault(entityId, Boolean.TRUE);
    }

    public static void setVisible(int entityId, boolean visible) {
        VISIBILITY_BY_ENTITY.put(entityId, visible);
    }

    public static void clear() {
        VISIBILITY_BY_ENTITY.clear();
    }
}
