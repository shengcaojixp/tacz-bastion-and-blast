package com.taczbastion.client;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.item.HelmetModuleItem;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * Peltor ComTac 导轨通讯降噪耳机客户端音效处理器：
 * - 削峰降噪：压低爆炸与近距离高分贝枪声，防止震耳；
 * - 拾音增强：适度放大周围脚步声、换弹拉栓与开门声，提升听声辨位清晰度。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ComTacAudioHandler {
    private ComTacAudioHandler() {
    }

    /**
     * 计算玩家头盔/主动降噪耳机对爆炸与闪光弹耳鸣（Tinnitus）的衰减比例（0.0=无衰减，最高约 0.82）。
     * - 主动降噪拾音耳机开启时按 HeadsetAudioProfile.blastScale() 提供强效护耳压限；
     * - 封闭重型盔壳（如 Altyn / Maska / Vulkan-5 等）提供被动隔音衰减。
     */
    public static float getPlayerTinnitusReduction(Player player) {
        if (player == null) {
            return 0.0F;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem th)) {
            return 0.0F;
        }
        TacticalHelmetItem.AcousticProfile acoustic = th.getAcousticProfile();
        boolean modularActive = th.supportsRailModules() && HelmetStorage.isHeadsetPowered(helmet);
        boolean builtInActive = th.hasBuiltInComms() && acoustic.allowsBuiltInAmplify() && HelmetStorage.areElectronicsUsable(helmet);
        if (modularActive || builtInActive) {
            String headsetKey = "";
            if (modularActive) {
                ItemStack hs = HelmetStorage.getModule(helmet, HelmetStorage.SLOT_HEADSET);
                if (hs.getItem() instanceof HelmetModuleItem hmi) {
                    headsetKey = hmi.getModelKey();
                }
            }
            boolean auxBoost = modularActive && HelmetStorage.isAuxPowerActive(helmet);
            com.taczbastion.item.HelmetModuleSpec.HeadsetAudioProfile audio =
                    com.taczbastion.item.HelmetModuleSpec.headsetAudioOf(headsetKey);
            float effectiveBlast = audio.effectiveBlastScale(auxBoost);
            return Math.max(0.0F, Math.min(0.82F, 1.0F - effectiveBlast));
        }
        if (acoustic.isMuffled()) {
            boolean visorClosed = (th.hasBuiltInVisor() || HelmetStorage.hasVisor(helmet))
                    && HelmetStorage.isVisorDown(helmet);
            float passiveScale = acoustic.blastScale() * (visorClosed ? 0.90F : 1.0F);
            return Math.max(0.0F, Math.min(0.55F, (1.0F - passiveScale) * 0.75F));
        }
        return 0.0F;
    }

    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        SoundInstance original = event.getSound();
        if (original == null || original instanceof AdjustedSoundInstance) {
            return;
        }
        SoundSource source = original.getSource();
        if (source == SoundSource.MUSIC || source == SoundSource.AMBIENT
                || source == SoundSource.RECORDS || source == SoundSource.VOICE
                || source == SoundSource.MASTER || original.isRelative()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) {
            return;
        }
        ResourceLocation loc = original.getLocation();
        String full = (loc.getNamespace() + ":" + loc.getPath()).toLowerCase(Locale.ROOT);
        // 耳鸣持续音与 TickableSoundInstance（如火池无缝循环声）自身维护 tick 音量/衰减，禁止用非 Tickable 包装破坏其生命周期
        if (original instanceof net.minecraft.client.resources.sounds.TickableSoundInstance
                || full.contains("blast_tinnitus_loop")) {
            return;
        }

        float tinnitusMuffle = com.taczbastion.client.blast.BlastClientEffects.getTinnitusMuffleFactor();
        float blastTinnitusMuffle = com.taczbastion.client.blast.BlastClientEffects.getBlastTinnitusMuffleFactor();
        boolean hasTinnitus = tinnitusMuffle < 0.995F;
        float tinnitusPitch = com.taczbastion.client.blast.BlastClientEffects.getTinnitusPitchFactor();

        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem th)) {
            if (hasTinnitus) {
                float muffle = isExplosionSound(full) ? blastTinnitusMuffle : tinnitusMuffle;
                event.setSound(new AdjustedSoundInstance(original, muffle, 0.0F, tinnitusPitch));
            }
            return;
        }
        TacticalHelmetItem.AcousticProfile acoustic = th.getAcousticProfile();
        boolean modularActive = th.supportsRailModules() && HelmetStorage.isHeadsetPowered(helmet);
        boolean builtInActive = th.hasBuiltInComms() && acoustic.allowsBuiltInAmplify() && HelmetStorage.areElectronicsUsable(helmet);

        double distSq = player.distanceToSqr(original.getX(), original.getY(), original.getZ());

        // 若未装配/开启主动降噪拾音耳机，且头盔属于封闭铁/钛重壳，则触发真实隔音闷声惩罚
        if (!modularActive && !builtInActive) {
            if (!acoustic.isMuffled()) {
                if (hasTinnitus) {
                    float muffle = isExplosionSound(full) ? blastTinnitusMuffle : tinnitusMuffle;
                    event.setSound(new AdjustedSoundInstance(original, muffle, 0.0F, tinnitusPitch));
                }
                return;
            }
            boolean visorClosed = (th.hasBuiltInVisor() || HelmetStorage.hasVisor(helmet))
                    && HelmetStorage.isVisorDown(helmet);
            float visorFactor = visorClosed ? acoustic.visorDownMultiplier() : 1.0F;
            float pitchScale = (visorClosed ? acoustic.pitchScale() * 0.96F : acoustic.pitchScale()) * tinnitusPitch;

            // 爆炸与高音冲击：重型壳体物理/电台隔音削弱并压低音调（保底不低于 0.65F 避免爆炸听感被方块声压过）
            if (isExplosionSound(full)) {
                float safeBlastScale = Math.max(0.65F, acoustic.blastScale());
                event.setSound(new AdjustedSoundInstance(original, safeBlastScale * blastTinnitusMuffle, 0.0F, pitchScale));
                return;
            }
            // 枪声：近距柔化，远距削弱且音调沉闷，降低远距离听声辨位清晰度
            if ((full.contains("tacz") && (full.contains("shoot") || full.contains("fire") || full.contains("gun")))
                    || full.contains("gunshot")) {
                float gunScale = (distSq <= 14.0D * 14.0D ? acoustic.gunNearScale() : acoustic.gunFarScale()) * visorFactor;
                event.setSound(new AdjustedSoundInstance(original, gunScale * tinnitusMuffle, 0.0F, pitchScale));
                return;
            }
            // 脚步、门窗、换弹、草丛水花、受击等战术环境细微声大幅闷声衰减（排除自己脚下极近声源）
            boolean isSelfStep = distSq < 1.25D * 1.25D && (full.contains("step") || full.contains("grass")
                    || full.contains("foliage") || full.contains("swim") || full.contains("splash"));
            if (!isSelfStep) {
                float muffleScale = Math.max(0.18F, acoustic.tacticalScale() * visorFactor) * tinnitusMuffle;
                event.setSound(new AdjustedSoundInstance(original, muffleScale, 0.0F, pitchScale));
            } else if (hasTinnitus) {
                event.setSound(new AdjustedSoundInstance(original, tinnitusMuffle, 0.0F, tinnitusPitch));
            }
            return;
        }

        String headsetKey = "";
        if (modularActive) {
            ItemStack hs = HelmetStorage.getModule(helmet, HelmetStorage.SLOT_HEADSET);
            if (hs.getItem() instanceof HelmetModuleItem hmi) {
                headsetKey = hmi.getModelKey();
            }
        }
        boolean auxBoost = modularActive && HelmetStorage.isAuxPowerActive(helmet);
        com.taczbastion.item.HelmetModuleSpec.HeadsetAudioProfile audio =
                com.taczbastion.item.HelmetModuleSpec.headsetAudioOf(headsetKey);
        float blastScale = audio.effectiveBlastScale(auxBoost);
        float gunScale = audio.effectiveGunScale(auxBoost);
        float gunDist = audio.gunDist();
        float pickupScale = audio.effectivePickupScale(auxBoost);
        float pickupMax = audio.pickupMax();

        // 1) 爆炸与冲击高音动态阈值压限（远距低声压保留原始空间清晰度，近距高声压平滑压限护耳；延迟至 SoundEngine resolve 后求值避免 NPE）
        if (isExplosionSound(full)) {
            float safeBlastScale = Math.max(0.65F, blastScale);
            if (full.startsWith("tacz_bnb:blast_")) {
                event.setSound(AdjustedSoundInstance.withSoftKnee(
                        original, 0.52F, safeBlastScale, blastTinnitusMuffle, 1.0F, tinnitusPitch));
            } else if (distSq <= 32.0D * 32.0D) {
                event.setSound(new AdjustedSoundInstance(original, safeBlastScale * blastTinnitusMuffle, 0.0F, tinnitusPitch));
            } else if (hasTinnitus) {
                event.setSound(new AdjustedSoundInstance(original, blastTinnitusMuffle, 0.0F, tinnitusPitch));
            }
            return;
        }

        // 2) 近距离高分贝枪声（含 TACZ）压限保护听觉，远距离枪声保留原音量方便听声辨位
        if ((full.contains("tacz") && (full.contains("shoot") || full.contains("fire") || full.contains("gun")))
                || full.contains("gunshot")) {
            if (distSq <= gunDist * gunDist) {
                event.setSound(new AdjustedSoundInstance(original, gunScale * tinnitusMuffle, 0.0F, tinnitusPitch));
            } else if (hasTinnitus) {
                event.setSound(new AdjustedSoundInstance(original, tinnitusMuffle, 0.0F, tinnitusPitch));
            }
            return;
        }

        // 3) 周围弱战术与环境音拾音放大（脚步、草丛/水花、门窗箱子、换弹/拉栓、生物低鸣等，排除自己脚下 1.2 格内）
        boolean isSelfFootstep = distSq < 1.25D * 1.25D && (full.contains("step") || full.contains("grass")
                || full.contains("foliage") || full.contains("swim") || full.contains("splash"));
        if (!isSelfFootstep && (full.contains("step") || full.contains("fall") || full.contains("land")
                || full.contains("door") || full.contains("trapdoor") || full.contains("gate")
                || full.contains("chest") || full.contains("barrel") || full.contains("lever") || full.contains("button")
                || full.contains("reload") || full.contains("bolt") || full.contains("slide") || full.contains("mag")
                || full.contains("cock") || full.contains("draw") || full.contains("holster") || full.contains("equip")
                || full.contains("bow") || full.contains("crossbow")
                || full.contains("grass") || full.contains("foliage") || full.contains("water") || full.contains("splash")
                || full.contains("swim") || full.contains("hurt") || full.contains("ambient"))) {
            event.setSound(new AdjustedSoundInstance(original, pickupScale * tinnitusMuffle, pickupMax, tinnitusPitch));
        } else if (hasTinnitus) {
            event.setSound(new AdjustedSoundInstance(original, tinnitusMuffle, 0.0F, tinnitusPitch));
        }
    }

    private static boolean isExplosionSound(String full) {
        if (full.contains("blast_fire") || full.contains("blast_smoke")
                || full.contains("blast_cough") || full.contains("blast_molotov")
                || full.contains("blast_furnace")) {
            return false;
        }
        return full.contains("explode") || full.contains("explosion") || full.contains("blast")
                || full.contains("detonate") || full.contains("thunder");
    }

    private static final class AdjustedSoundInstance implements SoundInstance {
        private final SoundInstance delegate;
        private final float scale;
        private final float maxVolume;
        private final float pitchScale;
        private final float compressThreshold;
        private final float compressRatio;

        private AdjustedSoundInstance(SoundInstance delegate, float scale, float maxVolume, float pitchScale) {
            this(delegate, scale, maxVolume, pitchScale, -1.0F, 1.0F);
        }

        private AdjustedSoundInstance(SoundInstance delegate, float scale, float maxVolume, float pitchScale,
                                      float compressThreshold, float compressRatio) {
            this.delegate = delegate;
            this.scale = scale;
            this.maxVolume = maxVolume;
            this.pitchScale = pitchScale;
            this.compressThreshold = compressThreshold;
            this.compressRatio = compressRatio;
        }

        private static AdjustedSoundInstance withSoftKnee(SoundInstance delegate, float threshold, float ratio,
                                                          float scale, float maxVolume, float pitchScale) {
            return new AdjustedSoundInstance(delegate, scale, maxVolume, pitchScale, threshold, ratio);
        }

        @Override
        public ResourceLocation getLocation() {
            return delegate.getLocation();
        }

        @Nullable
        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            return delegate.resolve(manager);
        }

        @Override
        public Sound getSound() {
            return delegate.getSound();
        }

        @Override
        public SoundSource getSource() {
            return delegate.getSource();
        }

        @Override
        public boolean isLooping() {
            return delegate.isLooping();
        }

        @Override
        public boolean isRelative() {
            return delegate.isRelative();
        }

        @Override
        public int getDelay() {
            return delegate.getDelay();
        }

        @Override
        public float getVolume() {
            float rawVol = delegate.getVolume();
            if (compressThreshold > 0.0F && rawVol > compressThreshold) {
                rawVol = compressThreshold + (rawVol - compressThreshold) * compressRatio;
            }
            float scaled = rawVol * scale;
            return maxVolume > 0.0F ? Math.min(maxVolume, scaled) : scaled;
        }

        @Override
        public float getPitch() {
            return delegate.getPitch() * pitchScale;
        }

        @Override
        public double getX() {
            return delegate.getX();
        }

        @Override
        public double getY() {
            return delegate.getY();
        }

        @Override
        public double getZ() {
            return delegate.getZ();
        }

        @Override
        public Attenuation getAttenuation() {
            return delegate.getAttenuation();
        }

        @Override
        public boolean canStartSilent() {
            return delegate.canStartSilent();
        }

        @Override
        public boolean canPlaySound() {
            return delegate.canPlaySound();
        }
    }
}
