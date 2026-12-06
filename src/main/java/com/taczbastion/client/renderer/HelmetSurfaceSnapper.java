package com.taczbastion.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.item.PlateCarrierStorage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 头盔真实外表面吸附器：
 * 从客户端已加载的 Bedrock .geo.json 缓存头盔外壳立方体边界（含旋转立方体变换），
 * 渲染弹孔时将贴花中心钳位在对应面片内部并紧贴外表面（0.04~0.10px），彻底消除边缘悬空与旋转面遮挡。
 */
public final class HelmetSurfaceSnapper {
    private static final float SURFACE_OFFSET = 0.04F;
    private static final float EDGE_MARGIN = 0.52F;
    private static final float DECAL_FOOTPRINT_HALF = 0.56F;
    private static final Map<String, List<ShellBox>> CACHE = new ConcurrentHashMap<>();

    private HelmetSurfaceSnapper() {
    }

    public static void clearCache() {
        CACHE.clear();
    }

    record ShellBox(
            float xMin, float xMax, float yMin, float yMax, float zMin, float zMax,
            float rotXDeg, float rotZDeg, float pivX, float pivY, float pivZ,
            float rawZMin, float rawZMax, float rawXMin, float rawXMax
    ) {
        float sx() {
            return xMax - xMin;
        }

        float sy() {
            return yMax - yMin;
        }

        float sz() {
            return zMax - zMin;
        }

        float frontZAt(float yPx) {
            if (rotXDeg == 0.0F) {
                return zMin;
            }
            double rad = Math.toRadians(-rotXDeg);
            return (float) (pivZ + (yPx - pivY) * Math.sin(rad) + (rawZMin - pivZ) * Math.cos(rad));
        }

        float backZAt(float yPx) {
            if (rotXDeg == 0.0F) {
                return zMax;
            }
            double rad = Math.toRadians(-rotXDeg);
            return (float) (pivZ + (yPx - pivY) * Math.sin(rad) + (rawZMax - pivZ) * Math.cos(rad));
        }

        float leftXAt(float yPx) {
            if (rotZDeg == 0.0F) {
                return xMin;
            }
            double rad = Math.toRadians(rotZDeg);
            return (float) (pivX + (rawXMin - pivX) * Math.cos(rad) - (yPx - pivY) * Math.sin(rad));
        }

        float rightXAt(float yPx) {
            if (rotZDeg == 0.0F) {
                return xMax;
            }
            double rad = Math.toRadians(rotZDeg);
            return (float) (pivX + (rawXMax - pivX) * Math.cos(rad) - (yPx - pivY) * Math.sin(rad));
        }
    }

    record SnappedPos(float xPx, float yPx, float zPx) {
    }

    static SnappedPos snap(String modelKey, int side, float xPx, float yPx, float zPx) {
        if (modelKey == null || modelKey.isEmpty()) {
            return new SnappedPos(xPx, yPx, zPx);
        }
        List<ShellBox> boxes = CACHE.computeIfAbsent(modelKey, HelmetSurfaceSnapper::loadShellBoxes);
        if (boxes.isEmpty()) {
            return new SnappedPos(xPx, yPx, zPx);
        }

        ShellBox best = null;
        float bestDistSq = Float.MAX_VALUE;
        for (ShellBox b : boxes) {
            if (!matchesSide(b, side)) {
                continue;
            }
            float distSq = distanceSqToFace(b, side, xPx, yPx, zPx);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = b;
            }
        }
        if (best == null) {
            return new SnappedPos(xPx, yPx, zPx);
        }

        float my = Math.min(EDGE_MARGIN, best.sy() * 0.42F);
        float clampedY = clampToRange(yPx, best.yMin() + my, best.yMax() - my);

        if (side == PlateCarrierStorage.DECAL_SIDE_FRONT) {
            float mx = Math.min(EDGE_MARGIN, best.sx() * 0.42F);
            float clampedX = clampToRange(xPx, best.xMin() + mx, best.xMax() - mx);
            float outerZ = best.frontZAt(clampedY);
            float extraTilt = 0.0F;
            for (ShellBox b : boxes) {
                if (matchesSide(b, side) && overlaps2D(b.xMin(), b.xMax(), b.yMin(), b.yMax(), clampedX, clampedY)) {
                    float bz = Math.min(b.frontZAt(clampedY - DECAL_FOOTPRINT_HALF), b.frontZAt(clampedY + DECAL_FOOTPRINT_HALF));
                    outerZ = Math.min(outerZ, bz);
                    if (b.rotXDeg() != 0.0F) {
                        extraTilt = Math.max(extraTilt, 0.06F);
                    }
                }
            }
            return new SnappedPos(clampedX, clampedY, outerZ - SURFACE_OFFSET - extraTilt);
        }
        if (side == PlateCarrierStorage.DECAL_SIDE_BACK) {
            float mx = Math.min(EDGE_MARGIN, best.sx() * 0.42F);
            float clampedX = clampToRange(xPx, best.xMin() + mx, best.xMax() - mx);
            float outerZ = best.backZAt(clampedY);
            float extraTilt = 0.0F;
            for (ShellBox b : boxes) {
                if (matchesSide(b, side) && overlaps2D(b.xMin(), b.xMax(), b.yMin(), b.yMax(), clampedX, clampedY)) {
                    float bz = Math.max(b.backZAt(clampedY - DECAL_FOOTPRINT_HALF), b.backZAt(clampedY + DECAL_FOOTPRINT_HALF));
                    outerZ = Math.max(outerZ, bz);
                    if (b.rotXDeg() != 0.0F) {
                        extraTilt = Math.max(extraTilt, 0.06F);
                    }
                }
            }
            return new SnappedPos(clampedX, clampedY, outerZ + SURFACE_OFFSET + extraTilt);
        }
        if (side == PlateCarrierStorage.DECAL_SIDE_LEFT) {
            float mz = Math.min(EDGE_MARGIN, best.sz() * 0.42F);
            float clampedZ = clampToRange(zPx, best.zMin() + mz, best.zMax() - mz);
            float outerX = best.leftXAt(clampedY);
            float extraTilt = 0.0F;
            for (ShellBox b : boxes) {
                if (matchesSide(b, side) && overlaps2D(b.zMin(), b.zMax(), b.yMin(), b.yMax(), clampedZ, clampedY)) {
                    float bx = Math.min(b.leftXAt(clampedY - DECAL_FOOTPRINT_HALF), b.leftXAt(clampedY + DECAL_FOOTPRINT_HALF));
                    outerX = Math.min(outerX, bx);
                    if (b.rotZDeg() != 0.0F) {
                        extraTilt = Math.max(extraTilt, 0.06F);
                    }
                }
            }
            return new SnappedPos(outerX - SURFACE_OFFSET - extraTilt, clampedY, clampedZ);
        }
        // DECAL_SIDE_RIGHT
        float mz = Math.min(EDGE_MARGIN, best.sz() * 0.42F);
        float clampedZ = clampToRange(zPx, best.zMin() + mz, best.zMax() - mz);
        float outerX = best.rightXAt(clampedY);
        float extraTilt = 0.0F;
        for (ShellBox b : boxes) {
            if (matchesSide(b, side) && overlaps2D(b.zMin(), b.zMax(), b.yMin(), b.yMax(), clampedZ, clampedY)) {
                float bx = Math.max(b.rightXAt(clampedY - DECAL_FOOTPRINT_HALF), b.rightXAt(clampedY + DECAL_FOOTPRINT_HALF));
                outerX = Math.max(outerX, bx);
                if (b.rotZDeg() != 0.0F) {
                    extraTilt = Math.max(extraTilt, 0.06F);
                }
            }
        }
        return new SnappedPos(outerX + SURFACE_OFFSET + extraTilt, clampedY, clampedZ);
    }

    private static boolean overlaps2D(float uMin, float uMax, float vMin, float vMax, float u, float v) {
        return uMax >= u - DECAL_FOOTPRINT_HALF && uMin <= u + DECAL_FOOTPRINT_HALF
                && vMax >= v - DECAL_FOOTPRINT_HALF && vMin <= v + DECAL_FOOTPRINT_HALF;
    }

    private static boolean matchesSide(ShellBox b, int side) {
        return switch (side) {
            case PlateCarrierStorage.DECAL_SIDE_FRONT -> b.zMin() <= -3.7F && b.sx() >= 1.4F;
            case PlateCarrierStorage.DECAL_SIDE_BACK -> b.zMax() >= 3.7F && b.sx() >= 1.4F;
            case PlateCarrierStorage.DECAL_SIDE_LEFT -> b.xMin() <= -3.7F && b.sz() >= 1.4F;
            case PlateCarrierStorage.DECAL_SIDE_RIGHT -> b.xMax() >= 3.7F && b.sz() >= 1.4F;
            default -> false;
        };
    }

    private static float distanceSqToFace(ShellBox b, int side, float xPx, float yPx, float zPx) {
        float dy = distToInterval(yPx, b.yMin() + 0.3F, b.yMax() - 0.3F);
        if (side == PlateCarrierStorage.DECAL_SIDE_FRONT || side == PlateCarrierStorage.DECAL_SIDE_BACK) {
            float dx = distToInterval(xPx, b.xMin() + 0.3F, b.xMax() - 0.3F);
            float outerBias = (side == PlateCarrierStorage.DECAL_SIDE_FRONT)
                    ? Math.max(0.0F, b.zMin() + 4.4F) * 0.15F
                    : Math.max(0.0F, 4.4F - b.zMax()) * 0.15F;
            return dx * dx + dy * dy + outerBias * outerBias;
        }
        float dz = distToInterval(zPx, b.zMin() + 0.3F, b.zMax() - 0.3F);
        float outerBias = (side == PlateCarrierStorage.DECAL_SIDE_LEFT)
                ? Math.max(0.0F, b.xMin() + 4.4F) * 0.15F
                : Math.max(0.0F, 4.4F - b.xMax()) * 0.15F;
        return dz * dz + dy * dy + outerBias * outerBias;
    }

    private static float distToInterval(float v, float lo, float hi) {
        if (lo > hi) {
            return Math.abs(v - (lo + hi) * 0.5F);
        }
        if (v < lo) {
            return lo - v;
        }
        if (v > hi) {
            return v - hi;
        }
        return 0.0F;
    }

    private static float clampToRange(float v, float lo, float hi) {
        if (lo >= hi) {
            return (lo + hi) * 0.5F;
        }
        return Math.max(lo, Math.min(hi, v));
    }

    private static List<ShellBox> loadShellBoxes(String modelKey) {
        ResourceLocation geoLoc = ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "models/bedrock/" + modelKey + ".geo.json");
        ResourceManager rm = Minecraft.getInstance().getResourceManager();
        Optional<Resource> resOpt = rm.getResource(geoLoc);
        if (resOpt.isEmpty()) {
            return Collections.emptyList();
        }
        try (Reader reader = new InputStreamReader(resOpt.get().open(), StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            JsonArray geos = root.getAsJsonArray("minecraft:geometry");
            if (geos == null || geos.isEmpty()) {
                return Collections.emptyList();
            }
            JsonArray bones = geos.get(0).getAsJsonObject().getAsJsonArray("bones");
            if (bones == null) {
                return Collections.emptyList();
            }
            List<ShellBox> result = new ArrayList<>();
            for (JsonElement boneEl : bones) {
                JsonArray cubes = boneEl.getAsJsonObject().getAsJsonArray("cubes");
                if (cubes == null) {
                    continue;
                }
                for (JsonElement cubeEl : cubes) {
                    JsonObject cube = cubeEl.getAsJsonObject();
                    JsonArray origin = cube.getAsJsonArray("origin");
                    JsonArray size = cube.getAsJsonArray("size");
                    if (origin == null || size == null || origin.size() < 3 || size.size() < 3) {
                        continue;
                    }
                    float ox = origin.get(0).getAsFloat();
                    float oy = origin.get(1).getAsFloat();
                    float oz = origin.get(2).getAsFloat();
                    float sx = size.get(0).getAsFloat();
                    float sy = size.get(1).getAsFloat();
                    float sz = size.get(2).getAsFloat();
                    if (oy < 0.8F || sy < 0.15F || Math.max(sx, sz) < 1.2F) {
                        continue;
                    }
                    float rx = 0.0F, ry = 0.0F, rz = 0.0F;
                    float px = 0.0F, py = 0.0F, pz = 0.0F;
                    if (cube.has("rotation")) {
                        JsonArray rot = cube.getAsJsonArray("rotation");
                        if (rot != null && rot.size() >= 3) {
                            rx = rot.get(0).getAsFloat();
                            ry = rot.get(1).getAsFloat();
                            rz = rot.get(2).getAsFloat();
                            if (Math.abs(rz) >= 15.0F && sx <= 0.35F) {
                                continue;
                            }
                        }
                    }
                    if (cube.has("pivot")) {
                        JsonArray piv = cube.getAsJsonArray("pivot");
                        if (piv != null && piv.size() >= 3) {
                            px = piv.get(0).getAsFloat();
                            py = piv.get(1).getAsFloat();
                            pz = piv.get(2).getAsFloat();
                        }
                    }

                    // 计算旋转后 8 个顶点的实际包围盒
                    float xMin = Float.MAX_VALUE, xMax = -Float.MAX_VALUE;
                    float yMin = Float.MAX_VALUE, yMax = -Float.MAX_VALUE;
                    float zMin = Float.MAX_VALUE, zMax = -Float.MAX_VALUE;
                    double radX = Math.toRadians(-rx);
                    double radY = Math.toRadians(-ry);
                    double radZ = Math.toRadians(rz);
                    for (int ix = 0; ix < 2; ix++) {
                        for (int iy = 0; iy < 2; iy++) {
                            for (int iz = 0; iz < 2; iz++) {
                                double vx = (ix == 0 ? ox : ox + sx) - px;
                                double vy = (iy == 0 ? oy : oy + sy) - py;
                                double vz = (iz == 0 ? oz : oz + sz) - pz;
                                if (rx != 0.0F) {
                                    double ny = vy * Math.cos(radX) - vz * Math.sin(radX);
                                    double nz = vy * Math.sin(radX) + vz * Math.cos(radX);
                                    vy = ny;
                                    vz = nz;
                                }
                                if (ry != 0.0F) {
                                    double nx = vx * Math.cos(radY) + vz * Math.sin(radY);
                                    double nz = -vx * Math.sin(radY) + vz * Math.cos(radY);
                                    vx = nx;
                                    vz = nz;
                                }
                                if (rz != 0.0F) {
                                    double nx = vx * Math.cos(radZ) - vy * Math.sin(radZ);
                                    double ny = vx * Math.sin(radZ) + vy * Math.cos(radZ);
                                    vx = nx;
                                    vy = ny;
                                }
                                float wx = (float) (vx + px);
                                float wy = (float) (vy + py);
                                float wz = (float) (vz + pz);
                                xMin = Math.min(xMin, wx);
                                xMax = Math.max(xMax, wx);
                                yMin = Math.min(yMin, wy);
                                yMax = Math.max(yMax, wy);
                                zMin = Math.min(zMin, wz);
                                zMax = Math.max(zMax, wz);
                            }
                        }
                    }

                    result.add(new ShellBox(
                            xMin, xMax, yMin, yMax, zMin, zMax,
                            rx, rz, px, py, pz,
                            oz, oz + sz, ox, ox + sx
                    ));
                }
            }
            return result;
        } catch (Exception e) {
            TaczBastionMod.LOGGER.debug("Failed to parse helmet shell boxes for {}", modelKey, e);
            return Collections.emptyList();
        }
    }
}
