package com.taczbastion.blast;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * 共享视线拾取与三维线段求距工具：
 * 供排爆钳拆弹、手持手雷右键挂载绊线与客户端交互提示精确命中极小布设地雷或纤细绊线。
 */
public final class ExplosiveRaycastHelper {
    private static final double TRIPWIRE_RAY_TOLERANCE = 0.18D;

    private ExplosiveRaycastHelper() {
    }

    @Nullable
    public static Entity findAimedTarget(Player player, double maxRange) {
        if (player == null) {
            return null;
        }
        return findAlongLook(player, maxRange, true, true, false);
    }

    @Nullable
    public static PlacedExplosiveEntity findAimedExplosive(Player player, double maxRange) {
        if (player == null) {
            return null;
        }
        Entity hit = findAlongLook(player, maxRange, true, false, false);
        return hit instanceof PlacedExplosiveEntity exp ? exp : null;
    }

    @Nullable
    public static TripwireEntity findAimedUnloadedTripwire(Player player, double maxRange) {
        if (player == null) {
            return null;
        }
        Entity hit = findAlongLook(player, maxRange, false, true, true);
        return hit instanceof TripwireEntity tw ? tw : null;
    }

    @Nullable
    private static Entity findAlongLook(
            Player player,
            double maxRange,
            boolean scanExplosives,
            boolean scanTripwires,
            boolean onlyUnloadedTripwire
    ) {
        Level level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 maxEnd = eye.add(look.scale(maxRange));

        BlockHitResult blockHit = level.clip(new ClipContext(
                eye, maxEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        double maxDist = (blockHit.getType() != HitResult.Type.MISS)
                ? eye.distanceTo(blockHit.getLocation()) + 0.08D
                : maxRange;
        Vec3 rayEnd = eye.add(look.scale(maxDist));

        AABB searchBox = new AABB(eye, rayEnd).inflate(1.5D);
        Entity best = null;
        double bestDistSq = Double.MAX_VALUE;

        if (scanExplosives) {
            List<PlacedExplosiveEntity> explosives = level.getEntitiesOfClass(
                    PlacedExplosiveEntity.class, searchBox, Entity::isAlive
            );
            for (PlacedExplosiveEntity exp : explosives) {
                AABB hitBox = exp.isBuried()
                        ? exp.getBoundingBox().inflate(0.20D, 0.16D, 0.20D)
                        : exp.getBoundingBox().inflate(0.10D);
                if (hitBox.contains(eye)) {
                    return exp;
                }
                Optional<Vec3> hitPos = hitBox.clip(eye, rayEnd);
                if (hitPos.isPresent()) {
                    double dSq = eye.distanceToSqr(hitPos.get());
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        best = exp;
                    }
                }
            }
        }

        if (scanTripwires) {
            List<TripwireEntity> tripwires = level.getEntitiesOfClass(
                    TripwireEntity.class, searchBox.inflate(24.5D), Entity::isAlive
            );
            for (TripwireEntity tw : tripwires) {
                if (onlyUnloadedTripwire && (!tw.hasAnchorB() || tw.hasGrenade() || tw.hasBoundExplosive())) {
                    continue;
                }
                for (TripwireEntity.Node node : tw.getNodes()) {
                    Vec3 pos = node.anchorPos();
                    AABB nodeBox = new AABB(pos.x - 0.20D, pos.y - 0.20D, pos.z - 0.20D,
                            pos.x + 0.20D, pos.y + 0.34D, pos.z + 0.20D);
                    Optional<Vec3> hitNode = nodeBox.contains(eye) ? Optional.of(eye) : nodeBox.clip(eye, rayEnd);
                    if (hitNode.isPresent()) {
                        double dSq = eye.distanceToSqr(hitNode.get());
                        if (dSq < bestDistSq) {
                            bestDistSq = dSq;
                            best = tw;
                        }
                    }
                }

                List<Vec3> wirePts = tw.getWirePoints();
                for (int i = 0; i + 1 < wirePts.size(); i++) {
                    Vec3 segA = wirePts.get(i);
                    Vec3 segB = wirePts.get(i + 1);
                    double segDistSq = segmentToSegmentDistanceSq(eye, rayEnd, segA, segB);
                    if (segDistSq <= TRIPWIRE_RAY_TOLERANCE * TRIPWIRE_RAY_TOLERANCE) {
                        double approxPlayerDistSq = pointToSegmentDistanceSq(eye, segA, segB);
                        if (approxPlayerDistSq < bestDistSq) {
                            bestDistSq = approxPlayerDistSq;
                            best = tw;
                        }
                    }
                }
            }
        }

        return best;
    }

    public static double distancePointToSegment(Vec3 p, Vec3 a, Vec3 b) {
        return Math.sqrt(pointToSegmentDistanceSq(p, a, b));
    }

    public static double pointToSegmentDistanceSq(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double abLenSq = ab.lengthSqr();
        if (abLenSq < 1.0E-8D) {
            return p.distanceToSqr(a);
        }
        double t = p.subtract(a).dot(ab) / abLenSq;
        t = Math.max(0.0D, Math.min(1.0D, t));
        Vec3 proj = a.add(ab.scale(t));
        return p.distanceToSqr(proj);
    }

    /**
     * 计算三维空间两条线段 [p1,q1] 与 [p2,q2] 的最短距离平方（Ericson 经典闭式解）。
     */
    public static double segmentToSegmentDistanceSq(Vec3 p1, Vec3 q1, Vec3 p2, Vec3 q2) {
        Vec3 d1 = q1.subtract(p1);
        Vec3 d2 = q2.subtract(p2);
        Vec3 r = p1.subtract(p2);
        double a = d1.dot(d1);
        double e = d2.dot(d2);
        double f = d2.dot(r);

        double s;
        double t;
        if (a <= 1.0E-8D && e <= 1.0E-8D) {
            return r.lengthSqr();
        }
        if (a <= 1.0E-8D) {
            s = 0.0D;
            t = Math.max(0.0D, Math.min(1.0D, f / e));
        } else {
            double c = d1.dot(r);
            if (e <= 1.0E-8D) {
                t = 0.0D;
                s = Math.max(0.0D, Math.min(1.0D, -c / a));
            } else {
                double b = d1.dot(d2);
                double denom = a * e - b * b;
                if (denom != 0.0D) {
                    s = Math.max(0.0D, Math.min(1.0D, (b * f - c * e) / denom));
                } else {
                    s = 0.0D;
                }
                t = (b * s + f) / e;
                if (t < 0.0D) {
                    t = 0.0D;
                    s = Math.max(0.0D, Math.min(1.0D, -c / a));
                } else if (t > 1.0D) {
                    t = 1.0D;
                    s = Math.max(0.0D, Math.min(1.0D, (b - c) / a));
                }
            }
        }
        Vec3 c1 = p1.add(d1.scale(s));
        Vec3 c2 = p2.add(d2.scale(t));
        return c1.distanceToSqr(c2);
    }
}
