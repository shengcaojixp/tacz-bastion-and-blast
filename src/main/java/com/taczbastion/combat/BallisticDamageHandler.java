package com.taczbastion.combat;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.resource.pojo.data.gun.ExtraDamage;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.api.event.BastionBallisticHitEvent;
import com.taczbastion.armor.HelmetCoverageProfile;
import com.taczbastion.armor.TaskLightBlockManager;
import com.taczbastion.entity.BallisticDummyEntity;
import com.taczbastion.entity.LinkedDummyTracker;
import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.network.BastionNetwork;
import com.taczbastion.registry.ModSounds;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.Optional;

/**
 * TACZ 枪械受伤事件处理器：
 * 1. 基于子弹射线与受击者真实碰撞盒交点区分“头部 / 胸腹核心区 / 6B45护肩护裆 / 腿脚与外侧手臂”；
 * 2. 腿脚及未防护手臂不吃头盔/防弹衣减伤；
 * 3. 每当耐久度跨越 25% 检查点（75%、50%、25%、0%）时，在本次子弹实际命中的具体网格部位生成破损弹痕。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BallisticDamageHandler {
    public static final String SLOT_TACTICAL_HELMET = "tactical_helmet";
    public static final String SLOT_PLATE_CARRIER = "plate_carrier";

    private enum BodyZone {
        TORSO_CORE,      // 胸腹/背部主插板覆盖区
        SOFT_APPENDAGE,  // 6B45 护裆/护肩凯夫拉软甲扩展区（吃不到硬插板）
        EXPOSED_LIMB     // 腿脚/外侧前臂未覆盖区（无护甲）
    }

    private static final double DUMMY_HEAD_MIN_Y = 1.545;

    private enum GunCategory {
        SIDEARM,        // 手枪 / 冲锋枪 / 霰弹枪：软甲与硬插板均能高效拦截且磨损很低
        RIFLE,          // 突击步枪 / 机枪：穿透软甲能力强，需硬插板扛伤
        SNIPER,         // 狙击步枪：高初速/大口径，严重压制软甲并重创 NIJ III 级插板
        HEAVY_ORDNANCE  // 火箭筒等重型直击武器
    }

    private record HitMetrics(
            double localY,
            EntityAnatomyProfile anatomy,
            double signedLateral,
            double absLateral,
            double signedForward
    ) {
        float torsoNormY() {
            return anatomy.computeTorsoNormY(localY);
        }

        float headNormY() {
            return anatomy.computeHeadNormY(localY);
        }
    }

    private record GunBallisticProfile(GunCategory category, float armorIgnore) {
        float softMitigationFactor() {
            return switch (category) {
                case SIDEARM -> 1.25f;
                case RIFLE -> 0.45f;
                case SNIPER -> 0.20f;
                case HEAVY_ORDNANCE -> 0.35f;
            };
        }

        float softWearFactor() {
            return switch (category) {
                case SIDEARM -> 0.45f;
                case RIFLE -> 1.35f;
                case SNIPER -> 2.00f;
                case HEAVY_ORDNANCE -> 1.50f;
            };
        }

        float plateMitigationFactor(int plateTier) {
            return switch (category) {
                case SIDEARM, RIFLE -> 1.00f;
                case SNIPER -> plateTier >= 4 ? 0.90f : 0.60f;
                case HEAVY_ORDNANCE -> 0.75f;
            };
        }

        float plateWearFactor(int plateTier) {
            return switch (category) {
                case SIDEARM -> 0.45f;
                case RIFLE -> 1.00f;
                case SNIPER -> plateTier >= 4 ? 1.35f : 1.60f;
                case HEAVY_ORDNANCE -> 1.50f;
            };
        }
    }

    private BallisticDamageHandler() {
    }

    /**
     * 为靶子向 TACZ 注册精确的头部爆头判定盒（头部视觉高度 Y>=1.545m），避免脖子与上胸误判为爆头。
     */
    public static void registerDummyHeadshotBox() {
        com.tacz.guns.config.util.HeadShotAABBConfigRead.addCheck(
                "tacz_bnb:ballistic_dummy [-0.35, 1.545, -0.35, 0.35, 2.08, 0.35]"
        );
    }

    @SubscribeEvent
    public static void onEntityHurtByGun(EntityHurtByGunEvent.Pre event) {
        if (event.getLogicalSide() != LogicalSide.SERVER) {
            return;
        }
        if (!(event.getHurtEntity() instanceof LivingEntity victim)) {
            return;
        }

        boolean frontHit = isFrontHit(event, victim);
        Vec3 hitPos = resolveBulletImpactPoint(event, victim);
        HitMetrics metrics = computeHitMetrics(victim, hitPos);

        if (victim instanceof BallisticDummyEntity dummy) {
            // 统一从 EntityAnatomyProfile 读取假人头部起始高度，避免碰撞箱底座偏移导致爆头/上胸错判
            boolean exactHeadshot = metrics.anatomy.isHeadshotHeight(metrics.localY);
            event.setHeadshot(exactHeadshot);
            dummy.markNextHitHeadshot(exactHeadshot);
        }

        float rawTotalDamage = event.getBaseAmount() * (event.isHeadShot() ? event.getHeadshotMultiplier() : 1.0f);
        GunBallisticProfile gunProfile = resolveGunProfile(event);
        float armorIgnore = gunProfile.armorIgnore();

        final String[] hitInfo = new String[2]; // [0]=命中部位key, [1]=护具状态文本

        if (event.isHeadShot()) {
            hitInfo[0] = "message.tacz_bnb.hit_head";
            LivingEntity helmetOwner = LinkedDummyTracker.resolveEffectiveHelmetOwner(victim);
            hitInfo[1] = handleHeadshotProtection(
                    event,
                    victim,
                    helmetOwner,
                    ArmorSlotHelper.getEquippedHelmet(helmetOwner),
                    gunProfile,
                    frontHit,
                    metrics,
                    hitInfo
            );
        } else {
            LivingEntity carrierOwner = LinkedDummyTracker.resolveEffectiveCarrierOwner(victim);
            hitInfo[1] = handleBodyProtection(
                    event,
                    victim,
                    carrierOwner,
                    ArmorSlotHelper.getEquippedCarrier(carrierOwner),
                    gunProfile,
                    frontHit,
                    metrics,
                    hitInfo
            );
        }

        if (hitInfo[0] == null) {
            hitInfo[0] = event.isHeadShot()
                    ? "message.tacz_bnb.hit_head"
                    : (frontHit ? "message.tacz_bnb.hit_front" : "message.tacz_bnb.hit_back");
        }

        float mult = event.isHeadShot() ? event.getHeadshotMultiplier() : 1.0f;
        float postArmorDamage = event.getBaseAmount() * mult;
        BastionBallisticHitEvent hitEvent = new BastionBallisticHitEvent(
                victim,
                event.getAttacker(),
                event.isHeadShot(),
                frontHit,
                armorIgnore,
                rawTotalDamage,
                postArmorDamage
        );
        MinecraftForge.EVENT_BUS.post(hitEvent);
        if (Math.abs(hitEvent.getFinalDamage() - postArmorDamage) > 1.0e-5f && mult > 1.0e-5f) {
            event.setBaseAmount(hitEvent.getFinalDamage() / mult);
        }

        if (victim instanceof ServerPlayer serverPlayer && event.isHeadShot()) {
            int sideSign = metrics.signedLateral >= 0.0 ? 1 : -1;
            BastionNetwork.sendHeadshotFlinch(serverPlayer, hitInfo[1] != null, sideSign, true, false);
        }

        if (victim instanceof BallisticDummyEntity dummy) {
            dummy.syncEquippedGearFlags();
            float finalDamage = event.getBaseAmount() * (event.isHeadShot() ? event.getHeadshotMultiplier() : 1.0f);
            if (dummy.isLinkedMode()) {
                int sideSign = metrics.signedLateral >= 0.0 ? 1 : -1;
                dummy.scheduleLinkedHitFeedback(
                        finalDamage,
                        event.isHeadShot(),
                        hitInfo[1] != null,
                        sideSign,
                        hitInfo[0]
                );
            }
            if (event.getAttacker() instanceof Player shooter) {
                String gearStatus = hitInfo[1] != null
                        ? hitInfo[1]
                        : Component.translatable("message.tacz_bnb.no_armor").getString();
                shooter.displayClientMessage(
                        Component.translatable(
                                "message.tacz_bnb.dummy_report",
                                Component.translatable(hitInfo[0]),
                                String.format("%.1f", rawTotalDamage),
                                String.format("%.1f", finalDamage),
                                gearStatus
                        ).withStyle(finalDamage < rawTotalDamage ? ChatFormatting.AQUA : ChatFormatting.YELLOW),
                        true
                );
            }
        }
    }

    private static GunBallisticProfile resolveGunProfile(EntityHurtByGunEvent.Pre event) {
        if (event.getGunId() == null) {
            return new GunBallisticProfile(GunCategory.RIFLE, 0.0f);
        }
        return TimelessAPI.getCommonGunIndex(event.getGunId())
                .map(index -> {
                    float armorIgnore = 0.0f;
                    ExtraDamage extra = index.getGunData().getBulletData().getExtraDamage();
                    if (extra != null) {
                        armorIgnore = extra.getArmorIgnore();
                    }
                    GunCategory category = mapGunCategory(index.getType());
                    return new GunBallisticProfile(category, armorIgnore);
                })
                .orElseGet(() -> new GunBallisticProfile(GunCategory.RIFLE, 0.0f));
    }

    private static GunCategory mapGunCategory(String type) {
        if (type == null) {
            return GunCategory.RIFLE;
        }
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "pistol", "smg", "shotgun" -> GunCategory.SIDEARM;
            case "sniper" -> GunCategory.SNIPER;
            case "rpg" -> GunCategory.HEAVY_ORDNANCE;
            default -> GunCategory.RIFLE;
        };
    }

    private static String handleHeadshotProtection(
            EntityHurtByGunEvent.Pre event,
            LivingEntity victim,
            LivingEntity helmetOwner,
            ItemStack helmetStack,
            GunBallisticProfile gunProfile,
            boolean frontHit,
            HitMetrics metrics,
            String[] hitInfo
    ) {
        if (!(helmetStack.getItem() instanceof TacticalHelmetItem helmet) || isBroken(helmetStack)) {
            return null;
        }

        ItemStack visorMod = HelmetStorage.getModule(helmetStack, HelmetStorage.SLOT_VISOR);
        boolean visorActive = helmet.supportsVisor()
                && (helmet.hasBuiltInVisor() || !visorMod.isEmpty())
                && (!HelmetStorage.hasVisor(helmetStack) || HelmetStorage.isVisorDown(helmetStack));
        HelmetModuleSpec.VisorCoverage visorCoverage = HelmetModuleSpec.VisorCoverage.NONE;
        if (visorActive) {
            HelmetModuleSpec visorSpec = HelmetModuleSpec.of(visorMod);
            visorCoverage = (visorSpec != null && visorSpec.visorCoverage() != HelmetModuleSpec.VisorCoverage.NONE)
                    ? visorSpec.visorCoverage()
                    : HelmetModuleSpec.VisorCoverage.FULL_FACE;
        }
        int helmetSide = resolveHelmetHitSide(event, victim, frontHit);
        HitMetrics decalMetrics = resolveHelmetDecalMetrics(event, victim, metrics);
        if (HelmetCoverageProfile.isExposedHeadHit(
                helmet.getModelKey(), helmetSide, decalMetrics.headNormY(), decalMetrics.absLateral(), visorCoverage)) {
            if (frontHit && decalMetrics.headNormY() < 0.60f && decalMetrics.absLateral() <= 0.15) {
                hitInfo[0] = "message.tacz_bnb.hit_face";
            }
            return null;
        }
        boolean isExposedFace = frontHit && decalMetrics.headNormY() < 0.60f && decalMetrics.absLateral() <= 0.15;
        if (isExposedFace) {
            hitInfo[0] = "message.tacz_bnb.hit_face_visor";
        }

        float armorIgnore = gunProfile.armorIgnore();
        TacticalHelmetItem.HardShellProfile hardShell = helmet.getHardShellProfile();
        float base = event.getBaseAmount();
        boolean ricocheted = false;
        if (hardShell != null && (gunProfile.category() == GunCategory.SIDEARM
                || (gunProfile.category() == GunCategory.RIFLE && armorIgnore < 0.35f))) {
            float chance = hardShell.ricochetChance()
                    * (gunProfile.category() == GunCategory.SIDEARM ? 1.0f : 0.45f);
            HelmetModuleSpec visorSpec = visorActive ? HelmetModuleSpec.of(visorMod) : null;
            if (isExposedFace && visorSpec != null && "helmet_mod_visor_ru_maska".equals(visorSpec.modelKey())) {
                chance += 0.08f;
            }
            if (victim.getRandom().nextFloat() < Math.min(0.45f, chance)) {
                ricocheted = true;
            }
        }

        int durabilityLoss;
        if (ricocheted) {
            event.setHeadshotMultiplier(1.0f);
            event.setBaseAmount(Math.max(0.5f, base * 0.14f));
            durabilityLoss = Math.max(1, Math.round(base * 0.25f));
        } else {
            float cappedMult = Math.min(event.getHeadshotMultiplier(), helmet.getHeadshotMultiplierCap());
            event.setHeadshotMultiplier(cappedMult);

            float apPenalty = Math.min(0.6f, armorIgnore * 0.5f);
            if (hardShell != null) {
                apPenalty *= (1.0f - hardShell.armorIgnoreResistance());
            }
            float shellGunFactor;
            if (hardShell != null) {
                shellGunFactor = switch (gunProfile.category()) {
                    case SIDEARM -> 1.25f;
                    case RIFLE -> hardShell.rifleFactor();
                    case SNIPER -> hardShell.sniperFactor();
                    case HEAVY_ORDNANCE -> 0.60f;
                };
            } else {
                shellGunFactor = gunProfile.softMitigationFactor();
            }
            float maxCap = hardShell != null ? 0.88f : 0.85f;
            float effectiveMitigation = helmet.getEffectiveHeadshotDamageReduction(helmetStack) * (1.0f - apPenalty);
            effectiveMitigation = Math.min(maxCap, effectiveMitigation * shellGunFactor);
            float mitigated = base * (1.0f - effectiveMitigation);
            event.setBaseAmount(Math.max(0.5f, mitigated));

            float wearMul = hardShell != null ? hardShell.wearFactor() : 1.0f;
            durabilityLoss = Math.max(1, Math.round(base * (0.8f + armorIgnore * 0.6f) * gunProfile.softWearFactor() * wearMul));
        }

        int helmetSpot = computeHelmetScarSpot(frontHit, metrics);
        float hNormX = (helmetSide == PlateCarrierStorage.DECAL_SIDE_LEFT || helmetSide == PlateCarrierStorage.DECAL_SIDE_RIGHT)
                ? clamp01((float) ((decalMetrics.signedForward() + 0.22) / 0.44))
                : clamp01((float) ((decalMetrics.signedLateral() + 0.22) / 0.44));
        float hNormY = decalMetrics.headNormY();
        damageItemAndMarkScar(
                helmetStack,
                durabilityLoss,
                helmetOwner,
                PlateCarrierStorage.TAG_HELMET_SCARS,
                helmetSpot,
                PlateCarrierStorage.HELMET_SCAR_COUNT,
                helmetSide,
                hNormX,
                hNormY
        );
        ArmorSlotHelper.saveEquippedHelmet(helmetOwner, helmetStack);
        if (helmetOwner instanceof BallisticDummyEntity linkedDummy && helmetOwner != victim) {
            linkedDummy.syncEquippedGearFlags();
        }
        if (ricocheted) {
            float pitch = 0.95f + victim.getRandom().nextFloat() * 0.14f;
            victim.level().playSound(null, victim.getX(), victim.getY() + 1.5, victim.getZ(),
                    ModSounds.ARMOR_RICOCHET.get(), SoundSource.PLAYERS, 0.84f, pitch);
        } else {
            float basePitch = hardShell != null ? 1.16f : 1.04f;
            playPlateImpactSound(victim, basePitch + victim.getRandom().nextFloat() * 0.08f);
        }

        int rem = helmetStack.getMaxDamage() - helmetStack.getDamageValue();
        String status = helmetStack.getHoverName().getString() + " " + rem + "/" + helmetStack.getMaxDamage();
        return ricocheted ? status + " [" + Component.translatable("message.tacz_bnb.ricochet").getString() + "]" : status;
    }

    private static String handleBodyProtection(
            EntityHurtByGunEvent.Pre event,
            LivingEntity victim,
            LivingEntity carrierOwner,
            ItemStack equippedCarrier,
            GunBallisticProfile gunProfile,
            boolean frontHit,
            HitMetrics metrics,
            String[] hitInfo
    ) {
        float armorIgnore = gunProfile.armorIgnore();
        PlateCarrierItem carrier = null;
        ItemStack carrierStack = equippedCarrier == null ? ItemStack.EMPTY : equippedCarrier;
        if (carrierStack.getItem() instanceof PlateCarrierItem c) {
            carrier = c;
        }

        boolean hasExtendedSoft = carrier != null && carrier.getSoftArmorMitigation() > 0.0f;
        boolean hasLeftShoulder = carrier != null && carrier.supportsModules()
                && PlateCarrierStorage.hasLeftShoulderModule(carrierStack);
        boolean hasRightShoulder = carrier != null && carrier.supportsModules()
                && PlateCarrierStorage.hasRightShoulderModule(carrierStack);
        boolean hasGroinArmor = carrier != null && carrier.supportsModules()
                && PlateCarrierStorage.hasGroinModule(carrierStack);
        BodyZone zone = classifyBodyZone(metrics, hasExtendedSoft, hasLeftShoulder, hasRightShoulder, hasGroinArmor);

        if (zone == BodyZone.EXPOSED_LIMB) {
            hitInfo[0] = "message.tacz_bnb.hit_limb";
            return null; // 手臂与腿脚未穿护甲，不减伤也不扣耐久
        }

        hitInfo[0] = (zone == BodyZone.SOFT_APPENDAGE)
                ? "message.tacz_bnb.hit_soft_zone"
                : (frontHit ? "message.tacz_bnb.hit_front" : "message.tacz_bnb.hit_back");

        if (carrier == null || carrierStack.isEmpty()) {
            return null;
        }

        int plateSlot = frontHit ? PlateCarrierStorage.SLOT_FRONT : PlateCarrierStorage.SLOT_BACK;
        String carrierScarKey = frontHit ? PlateCarrierStorage.TAG_FRONT_SCARS : PlateCarrierStorage.TAG_BACK_SCARS;
        int torsoSpot = computeTorsoScarSpot(metrics);
        float tNormX = clamp01((float) ((metrics.signedLateral + 0.28) / 0.56));
        float tNormY = metrics.torsoNormY();
        float base = event.getBaseAmount();

        if (zone == BodyZone.TORSO_CORE && carrier.supportsPlates()) {
            ItemStack plateStack = PlateCarrierStorage.getPlate(carrierStack, plateSlot);
            if (plateStack.getItem() instanceof BallisticPlateItem plate && !isBroken(plateStack)) {
                int plateTier = plate.getProtectionTier();
                float mitigation = Math.min(0.95f,
                        plate.getEffectiveMitigation(armorIgnore) * gunProfile.plateMitigationFactor(plateTier));
                float afterPlate = base * (1.0f - mitigation);

                int durabilityLoss = Math.max(1,
                        Math.round(base * (1.3f + armorIgnore * 1.0f) * gunProfile.plateWearFactor(plateTier)));
                damageItemAndMarkScar(
                        plateStack,
                        durabilityLoss,
                        carrierOwner,
                        PlateCarrierStorage.TAG_PLATE_SCARS,
                        torsoSpot,
                        PlateCarrierStorage.TORSO_SCAR_COUNT,
                        frontHit,
                        tNormX,
                        tNormY
                );
                PlateCarrierStorage.setPlate(carrierStack, plateSlot, plateStack);

                String linerReport = "";
                float softMitigation = carrier.getSoftArmorMitigation();
                if (softMitigation > 0.0f && !PlateCarrierStorage.isSideSoftBroken(carrierStack, frontHit)) {
                    float secondaryCushion = softMitigation * (1.0f - Math.min(0.6f, armorIgnore * 0.45f));
                    afterPlate *= (1.0f - secondaryCushion);

                    int linerWear = Math.max(1, Math.round(durabilityLoss * 0.25f));
                    damageCarrierSideAndMarkScar(
                            carrierStack,
                            linerWear,
                            carrierOwner,
                            carrierScarKey,
                            torsoSpot,
                            PlateCarrierStorage.TORSO_SCAR_COUNT,
                            frontHit,
                            tNormX,
                            tNormY
                    );

                    int linerRem = Math.max(0, carrierStack.getMaxDamage() - PlateCarrierStorage.getSideSoftWear(carrierStack, frontHit));
                    linerReport = " | " + Component.translatable(
                            "message.tacz_bnb.liner_wear",
                            linerRem,
                            carrierStack.getMaxDamage()
                    ).getString();
                }

                event.setBaseAmount(Math.max(0.5f, afterPlate));
                ArmorSlotHelper.saveEquippedCarrier(carrierOwner, carrierStack);
                if (carrierOwner instanceof BallisticDummyEntity linkedDummy && carrierOwner != victim) {
                    linkedDummy.syncEquippedGearFlags();
                }
                playPlateImpactSound(victim, 0.94f + victim.getRandom().nextFloat() * 0.12f);

                int rem = plateStack.getMaxDamage() - plateStack.getDamageValue();
                return plateStack.getHoverName().getString() + " " + rem + "/" + plateStack.getMaxDamage() + linerReport;
            }
        }

        // 无有效插板或命中 6B45 护肩/护裆 -> 由内置软甲按受击面(正面/背面)独立承伤，并在 25% 耐久检查点刻下局部破损
        float softMitigation = carrier.getSoftArmorMitigation();
        if (softMitigation > 0.0f && !PlateCarrierStorage.isSideSoftBroken(carrierStack, frontHit)) {
            float effectiveSoft = softMitigation * (1.0f - Math.min(0.75f, armorIgnore));
            effectiveSoft = Math.min(0.80f, effectiveSoft * gunProfile.softMitigationFactor());
            event.setBaseAmount(Math.max(0.5f, base * (1.0f - effectiveSoft)));

            int linerLoss = Math.max(1,
                    Math.round(base * (1.6f + armorIgnore * 1.0f) * gunProfile.softWearFactor()));
            damageCarrierSideAndMarkScar(
                    carrierStack,
                    linerLoss,
                    carrierOwner,
                    carrierScarKey,
                    torsoSpot,
                    PlateCarrierStorage.TORSO_SCAR_COUNT,
                    frontHit,
                    tNormX,
                    tNormY
            );
            ArmorSlotHelper.saveEquippedCarrier(carrierOwner, carrierStack);
            if (carrierOwner instanceof BallisticDummyEntity linkedDummy && carrierOwner != victim) {
                linkedDummy.syncEquippedGearFlags();
            }
            playSoftImpactSound(victim, 0.94f + victim.getRandom().nextFloat() * 0.12f);

            int rem = Math.max(0, carrierStack.getMaxDamage() - PlateCarrierStorage.getSideSoftWear(carrierStack, frontHit));
            return carrierStack.getHoverName().getString() + " " + rem + "/" + carrierStack.getMaxDamage();
        }
        return null;
    }

    /**
     * 先对未膨胀的真实碰撞盒求交点，若受延迟补偿影响擦边再回退到微膨胀盒，避免斜射把胸腹误判到侧边四肢
     */
    private static Vec3 resolveBulletImpactPoint(EntityHurtByGunEvent.Pre event, LivingEntity victim) {
        if (event.getBullet() == null) {
            return victim.position().add(0.0, victim.getBbHeight() * 0.65, 0.0);
        }
        Vec3 pos = event.getBullet().position();
        Vec3 vel = event.getBullet().getDeltaMovement();
        if (vel.lengthSqr() > 1.0E-6) {
            // 确保射线起点始终退回到实体碰撞盒之外，避免近距离命中时 AABB.clip 直接返回盒内坐标
            Vec3 dir = vel.normalize();
            double stepBack = Math.max(1.5, vel.length());
            Vec3 rayStart = pos.subtract(dir.scale(stepBack));
            Vec3 rayEnd = pos.add(dir.scale(Math.max(3.0, vel.length() * 2.0)));

            AABB exactBox = victim.getBoundingBox();
            Optional<Vec3> exactHit = exactBox.clip(rayStart, rayEnd);
            if (exactHit.isPresent()) {
                return exactHit.get();
            }
            Optional<Vec3> inflatedHit = exactBox.inflate(0.18).clip(rayStart, rayEnd);
            if (inflatedHit.isPresent()) {
                Vec3 h = inflatedHit.get();
                return new Vec3(
                        Math.max(exactBox.minX, Math.min(exactBox.maxX, h.x)),
                        Math.max(exactBox.minY, Math.min(exactBox.maxY, h.y)),
                        Math.max(exactBox.minZ, Math.min(exactBox.maxZ, h.z))
                );
            }
        }
        return pos;
    }

    /**
     * 头盔弹孔专用射线求交：对实际头部宽度（±0.25 格）求交，避免外层身体碰撞盒把斜射或边缘命中提前截断在空气边缘。
     */
    private static HitMetrics resolveHelmetDecalMetrics(
            EntityHurtByGunEvent.Pre event,
            LivingEntity victim,
            HitMetrics fallback
    ) {
        if (event.getBullet() == null) {
            return fallback;
        }
        Vec3 pos = event.getBullet().position();
        Vec3 vel = event.getBullet().getDeltaMovement();
        if (vel.lengthSqr() <= 1.0E-6) {
            return fallback;
        }
        Vec3 dir = vel.normalize();
        double stepBack = Math.max(1.5, vel.length());
        Vec3 rayStart = pos.subtract(dir.scale(stepBack));
        Vec3 rayEnd = pos.add(dir.scale(Math.max(3.0, vel.length() * 2.0)));
        double headHalfW = 0.25;
        AABB headBox = new AABB(
                victim.getX() - headHalfW,
                victim.getY() + fallback.anatomy().headMinY(),
                victim.getZ() - headHalfW,
                victim.getX() + headHalfW,
                victim.getBoundingBox().maxY + 0.06,
                victim.getZ() + headHalfW
        );
        Optional<Vec3> hit = headBox.clip(rayStart, rayEnd);
        return hit.map(vec3 -> computeHitMetrics(victim, vec3)).orElse(fallback);
    }

    private static HitMetrics computeHitMetrics(LivingEntity victim, Vec3 hitPos) {
        double localY = hitPos.y - victim.getY();
        EntityAnatomyProfile anatomy = EntityAnatomyProfile.of(victim);

        double yawRad = Math.toRadians(victim.yBodyRot);
        // 与 MC yBodyRot 对齐的向右单位向量：面向正南(yaw=0,+Z)时右方为西(-X)
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        double dx = hitPos.x - victim.getX();
        double dz = hitPos.z - victim.getZ();
        double signedLat = dx * rightX + dz * rightZ;
        double signedFwd = dx * fwdX + dz * fwdZ;
        return new HitMetrics(localY, anatomy, signedLat, Math.abs(signedLat), signedFwd);
    }

    /**
     * 基于 EntityAnatomyProfile 的真实米制高度划分身体区域：
     * - 核心区：waistY..shoulderY 且横向在核心宽内；
     * - 护裆/护肩扩展区：groinMinY..waistY 与上臂肩部区域。
     */
    private static BodyZone classifyBodyZone(
            HitMetrics m,
            boolean hasExtendedSoftArmor,
            boolean hasLeftShoulderArmor,
            boolean hasRightShoulderArmor,
            boolean hasGroinArmor
    ) {
        double minY = hasGroinArmor ? m.anatomy.groinMinY() : m.anatomy.waistY();
        if (m.localY < minY) {
            return BodyZone.EXPOSED_LIMB;
        }

        double coreHalfWidth = hasExtendedSoftArmor ? 0.295 : 0.285;
        if (m.localY >= m.anatomy.waistY() && m.localY <= m.anatomy.shoulderY() && m.absLateral <= coreHalfWidth) {
            return BodyZone.TORSO_CORE;
        }

        double shoulderMinY = m.anatomy.waistY() + (m.anatomy.shoulderY() - m.anatomy.waistY()) * 0.52;
        boolean hitGroin = hasGroinArmor && m.localY >= m.anatomy.groinMinY() && m.localY < m.anatomy.waistY() && m.absLateral <= 0.24;
        boolean sideHasShoulder = (m.signedLateral > 0) ? hasRightShoulderArmor : hasLeftShoulderArmor;
        boolean hitShoulder = sideHasShoulder && m.localY >= shoulderMinY && m.localY <= m.anatomy.shoulderY() && m.absLateral <= 0.38;
        if (hitGroin || hitShoulder) {
            return BodyZone.SOFT_APPENDAGE;
        }
        return BodyZone.EXPOSED_LIMB;
    }

    private static int computeTorsoScarSpot(HitMetrics m) {
        float ty = m.torsoNormY();
        int row = (ty >= 0.62f) ? 0 : (ty >= 0.32f ? 1 : 2);
        // 左右偏移 >=6.5cm 即刻划分到左/右侧胸腹格，避免微偏靶心全挤到正中列
        int col = (m.signedLateral > 0.065) ? 0 : (m.signedLateral < -0.065 ? 2 : 1);
        return row * 3 + col;
    }

    private static int computeHelmetScarSpot(boolean frontHit, HitMetrics m) {
        if (frontHit) {
            if (m.signedLateral > 0.08) {
                return 0; // 前右
            }
            if (m.signedLateral < -0.08) {
                return 2; // 前左
            }
            return 1; // 前中
        }
        if (m.absLateral > 0.12) {
            return m.signedLateral > 0.0 ? 3 : 4; // 右侧 / 左侧
        }
        return 5; // 后脑
    }

    private static void damageItemAndMarkScar(
            ItemStack stack,
            int amount,
            LivingEntity victim,
            String scarNbtKey,
            int spotIdx,
            int maxSpots,
            boolean frontHit,
            float normX,
            float normY
    ) {
        damageItemAndMarkScar(
                stack, amount, victim, scarNbtKey, spotIdx, maxSpots,
                frontHit ? PlateCarrierStorage.DECAL_SIDE_FRONT : PlateCarrierStorage.DECAL_SIDE_BACK,
                normX, normY
        );
    }

    private static void damageItemAndMarkScar(
            ItemStack stack,
            int amount,
            LivingEntity victim,
            String scarNbtKey,
            int spotIdx,
            int maxSpots,
            int decalSide,
            float normX,
            float normY
    ) {
        if (!stack.isDamageableItem() || amount <= 0 || stack.getMaxDamage() <= 0) {
            return;
        }
        int prevStep = PlateCarrierStorage.getQuarterWearStep(stack.getDamageValue(), stack.getMaxDamage());
        damageItemStack(stack, amount, victim);
        int nextStep = PlateCarrierStorage.getQuarterWearStep(stack.getDamageValue(), stack.getMaxDamage());
        if (nextStep > prevStep) {
            PlateCarrierStorage.recordHitScar(stack, scarNbtKey, spotIdx, maxSpots, nextStep - prevStep);
        }
        PlateCarrierStorage.recordHitDecal(stack, decalSide, normX, normY, victim.getRandom().nextInt(256));
    }

    private static void damageCarrierSideAndMarkScar(
            ItemStack carrierStack,
            int amount,
            LivingEntity victim,
            String scarNbtKey,
            int spotIdx,
            int maxSpots,
            boolean frontHit,
            float normX,
            float normY
    ) {
        if (!carrierStack.isDamageableItem() || amount <= 0 || carrierStack.getMaxDamage() <= 0) {
            return;
        }
        int prevWear = PlateCarrierStorage.getSideSoftWear(carrierStack, frontHit);
        int prevStep = PlateCarrierStorage.getQuarterWearStep(prevWear, carrierStack.getMaxDamage());
        int nextWear = PlateCarrierStorage.damageSideSoft(carrierStack, frontHit, amount);
        int nextStep = PlateCarrierStorage.getQuarterWearStep(nextWear, carrierStack.getMaxDamage());
        if (nextStep > prevStep) {
            PlateCarrierStorage.recordHitScar(carrierStack, scarNbtKey, spotIdx, maxSpots, nextStep - prevStep);
        }
        PlateCarrierStorage.recordHitDecal(carrierStack, frontHit, normX, normY, victim.getRandom().nextInt(256));
        if (prevWear < carrierStack.getMaxDamage() && nextWear >= carrierStack.getMaxDamage()) {
            victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                    ModSounds.ARMOR_SHATTER.get(), SoundSource.PLAYERS, 0.86f,
                    0.84f + victim.getRandom().nextFloat() * 0.08f);
        }
    }

    private static float clamp01(float v) {
        return Math.max(0.05F, Math.min(0.95F, v));
    }

    private static int resolveHelmetHitSide(EntityHurtByGunEvent.Pre event, LivingEntity victim, boolean frontHit) {
        Vec3 incoming = resolveIncomingHorizDir(event, victim);
        if (incoming == null) {
            return frontHit ? PlateCarrierStorage.DECAL_SIDE_FRONT : PlateCarrierStorage.DECAL_SIDE_BACK;
        }
        double yawRad = Math.toRadians(victim.yBodyRot);
        Vec3 fwd = new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
        Vec3 right = new Vec3(-Math.cos(yawRad), 0.0, -Math.sin(yawRad));
        double dotFwd = fwd.dot(incoming);
        double dotRight = right.dot(incoming);
        if (Math.abs(dotRight) > Math.abs(dotFwd)) {
            return dotRight > 0.0 ? PlateCarrierStorage.DECAL_SIDE_LEFT : PlateCarrierStorage.DECAL_SIDE_RIGHT;
        }
        return dotFwd <= 0.0 ? PlateCarrierStorage.DECAL_SIDE_FRONT : PlateCarrierStorage.DECAL_SIDE_BACK;
    }

    private static Vec3 resolveIncomingHorizDir(EntityHurtByGunEvent.Pre event, LivingEntity victim) {
        Vec3 incomingDir = null;
        if (event.getBullet() != null && event.getBullet().getDeltaMovement().lengthSqr() > 1.0E-6) {
            Vec3 vel = event.getBullet().getDeltaMovement();
            incomingDir = new Vec3(vel.x, 0.0, vel.z);
        } else if (event.getAttacker() != null) {
            Vec3 diff = victim.position().subtract(event.getAttacker().position());
            incomingDir = new Vec3(diff.x, 0.0, diff.z);
        }
        if (incomingDir == null || incomingDir.lengthSqr() < 1.0E-5) {
            return null;
        }
        return incomingDir.normalize();
    }

    private static boolean isFrontHit(EntityHurtByGunEvent.Pre event, LivingEntity victim) {
        double yawRad = Math.toRadians(victim.yBodyRot);
        Vec3 bodyFwd = new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
        Vec3 incomingDir = resolveIncomingHorizDir(event, victim);
        if (incomingDir == null) {
            return true;
        }
        return bodyFwd.dot(incomingDir) <= 0.0;
    }

    private static boolean isBroken(ItemStack stack) {
        return stack.isEmpty() || (stack.isDamageableItem() && stack.getDamageValue() >= stack.getMaxDamage());
    }

    private static void damageItemStack(ItemStack stack, int amount, LivingEntity victim) {
        if (!stack.isDamageableItem() || amount <= 0) {
            return;
        }
        int maxDmg = stack.getMaxDamage();
        int nextDamage = (int) Math.min((long) maxDmg, (long) stack.getDamageValue() + Math.max(0, amount));
        stack.setDamageValue(nextDamage);
        if (nextDamage >= stack.getMaxDamage()) {
            if (stack.getItem() instanceof TacticalHelmetItem && !HelmetStorage.areElectronicsUsable(stack)) {
                TaskLightBlockManager.clearPlayerLight(victim.getUUID());
            }
            victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                    ModSounds.ARMOR_SHATTER.get(), SoundSource.PLAYERS, 0.92f,
                    0.96f + victim.getRandom().nextFloat() * 0.10f);
        }
    }

    private static void playPlateImpactSound(LivingEntity victim, float pitch) {
        victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                ModSounds.ARMOR_IMPACT_PLATE.get(), SoundSource.PLAYERS, 0.74f, pitch);
    }

    private static void playSoftImpactSound(LivingEntity victim, float pitch) {
        victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                ModSounds.ARMOR_IMPACT_SOFT.get(), SoundSource.PLAYERS, 0.68f, pitch);
    }
}
