package dev.titledneon.gearweathering.effects;

import dev.titledneon.gearweathering.GearWeatheringClient;
import dev.titledneon.gearweathering.config.GearWeatheringConfig;
import dev.titledneon.gearweathering.state.DebugWeatheringOverrides;
import dev.titledneon.gearweathering.state.DurabilityStage;
import dev.titledneon.gearweathering.state.GearWeatheringState;
import dev.titledneon.gearweathering.state.WeatheringTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Pure client-side particle &amp; subtle ambient audio feedback for environmental weathering and physical wear:
 * melting frost/snow steam (+ soft campfire sizzle), real water droplets dripping off sleeves &amp; held swords,
 * thunderstorm static arcs snapping off steel, desert/badlands sand &amp; snow/mud boot flakes, cold breath mist,
 * 30s smoldering Nether embers, critical durability mining &amp; combat sparks, steel-on-steel clash sparks,
 * and anvil repair forge bursts.
 */
public final class WeatheringParticleEffects {
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private WeatheringParticleEffects() {
    }

    public static void tickPlayerParticles(ClientLevel level, Player player, GearWeatheringState state, boolean isLocalPlayer) {
        GearWeatheringConfig config = GearWeatheringClient.config();
        if (!config.enableWeatheringParticles) {
            return;
        }
        RandomSource random = level.getRandom();
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();

        // 1. Melting frost / boot snow / rapid campfire drying steam (+ subtle soft steam hiss)
        boolean steaming = (config.enableFrost && state.isFrostMeltingRapidly())
                || (config.enableRainWetness && state.isDryingRapidly());
        if (steaming) {
            int count = random.nextFloat() < 0.75f ? 2 : 1;
            for (int i = 0; i < count; i++) {
                double ox = (random.nextDouble() - 0.5) * 0.75;
                double oy = 0.85 + random.nextDouble() * 0.80;
                double oz = (random.nextDouble() - 0.5) * 0.75;
                level.addParticle(
                        ParticleTypes.WHITE_SMOKE,
                        x + ox, y + oy, z + oz,
                        (random.nextDouble() - 0.5) * 0.015,
                        0.03 + random.nextDouble() * 0.025,
                        (random.nextDouble() - 0.5) * 0.015
                );
            }
            if (isLocalPlayer && config.enableAmbientSounds && state.canPlaySteamSound(WeatheringTracker.currentTick())) {
                level.playLocalSound(
                        x, y + 1.0, z,
                        SoundEvents.FIRE_EXTINGUISH,
                        SoundSource.AMBIENT,
                        0.06f,
                        1.85f + random.nextFloat() * 0.25f,
                        false
                );
            }
        }

        // 2. Real water droplets dripping off BOTH sleeves/cuffs AND off the held sword/tool!
        float wetness = isLocalPlayer ? DebugWeatheringOverrides.effectiveWetness(state) : state.wetnessLevel();
        if (config.enableRainWetness && wetness > 0.18f && !player.isInWater()) {
            spawnSleeveAndArmorDrips(level, player, wetness, random);
            spawnHeldWeaponDrips(level, player, wetness, isLocalPlayer, random);
        }

        // 3. Thunderstorm static electric micro-sparks snapping off helmet, pauldrons & held weapon tip
        float storm = isLocalPlayer ? DebugWeatheringOverrides.effectiveStorm(state) : state.stormChargeLevel();
        if (config.enableThunderStatic && storm > 0.22f && !player.isInWater()) {
            spawnStormStaticSparks(level, player, storm, isLocalPlayer, random);
        }

        // 4. Mud washing off in river or rain
        if (config.enableMud && state.isMudWashingOff() && random.nextFloat() < 0.65f) {
            double ox = (random.nextDouble() - 0.5) * 0.55;
            double oy = 0.1 + random.nextDouble() * 0.55;
            double oz = (random.nextDouble() - 0.5) * 0.55;
            level.addParticle(
                    ParticleTypes.SPLASH,
                    x + ox, y + oy, z + oz,
                    (random.nextDouble() - 0.5) * 0.04,
                    0.02,
                    (random.nextDouble() - 0.5) * 0.04
            );
        }

        // 5. Physical sand / snow / mud dust flaking off boots while walking
        if (state.movingOnGround() && !player.isInWater()) {
            float sand = isLocalPlayer ? DebugWeatheringOverrides.effectiveSand(state) : state.sandLevel();
            float mud = isLocalPlayer ? DebugWeatheringOverrides.effectiveMud(state) : state.mudLevel();
            float bootSnow = isLocalPlayer ? DebugWeatheringOverrides.effectiveBootSnow(state) : state.bootSnowLevel();

            if (config.enableSand && sand > 0.32f && random.nextFloat() < (0.28f + sand * 0.35f)) {
                boolean redSand = isLocalPlayer ? DebugWeatheringOverrides.effectiveRedSand(state) : state.redSandTone();
                spawnBootFlake(level, player, (redSand ? Blocks.RED_SAND : Blocks.SAND).defaultBlockState(), random);
            } else if (config.enableMud && mud > 0.42f && random.nextFloat() < 0.24f) {
                spawnBootFlake(level, player, Blocks.MUD.defaultBlockState(), random);
            } else if (config.enableFrost && bootSnow > 0.42f && random.nextFloat() < 0.24f) {
                spawnBootFlake(level, player, Blocks.SNOW_BLOCK.defaultBlockState(), random);
            }
        }

        // 6. Subtle cold breath puff in freezing biomes (3rd-person & other players only — never blocks 1st-person aim)
        if (config.enableFrost && state.inColdBiome() && !player.isInWater()) {
            boolean firstPerson = isLocalPlayer && Minecraft.getInstance().options.getCameraType().isFirstPerson();
            if (!firstPerson && (WeatheringTracker.currentTick() + Math.abs(player.getId() * 13L)) % 70L < 5L && random.nextFloat() < 0.55f) {
                Vec3 look = player.getLookAngle().normalize();
                Vec3 mouth = player.getEyePosition().add(look.scale(0.28)).add(0.0, -0.14, 0.0);
                level.addParticle(
                        ParticleTypes.WHITE_SMOKE,
                        mouth.x, mouth.y, mouth.z,
                        look.x * 0.025 + (random.nextDouble() - 0.5) * 0.008,
                        0.008 + random.nextDouble() * 0.006,
                        look.z * 0.025 + (random.nextDouble() - 0.5) * 0.008
                );
            }
        }

        // 7. Critical armor warning sparks when taking a hit while wearing <15% armor
        if (config.enableCriticalSparks && state.tookDamageThisStep() && hasCriticalArmor(player)) {
            spawnCriticalArmorDamageSparks(level, player, random);
        }

        // 8. Smoldering Nether ash and glowing embers (30 seconds after Nether combat)
        float ashLevel = isLocalPlayer ? DebugWeatheringOverrides.effectiveAsh(state) : state.ashEmberLevel();
        if (config.enableNetherAsh && ashLevel > 0.06f) {
            if (random.nextFloat() < (0.25f + ashLevel * 0.55f)) {
                double ox = (random.nextDouble() - 0.5) * 0.85;
                double oy = 0.45 + random.nextDouble() * 1.25;
                double oz = (random.nextDouble() - 0.5) * 0.85;
                level.addParticle(
                        ParticleTypes.ASH,
                        x + ox, y + oy, z + oz,
                        (random.nextDouble() - 0.5) * 0.02,
                        0.015 + random.nextDouble() * 0.02,
                        (random.nextDouble() - 0.5) * 0.02
                );
            }
            if (random.nextFloat() < (0.14f + ashLevel * 0.42f)) {
                double ox = (random.nextDouble() - 0.5) * 0.72;
                double oy = 0.65 + random.nextDouble() * 1.05;
                double oz = (random.nextDouble() - 0.5) * 0.72;
                level.addParticle(
                        random.nextFloat() < 0.72f ? ParticleTypes.SMALL_FLAME : ParticleTypes.SMOKE,
                        x + ox, y + oy, z + oz,
                        (random.nextDouble() - 0.5) * 0.015,
                        0.02 + random.nextDouble() * 0.025,
                        (random.nextDouble() - 0.5) * 0.015
                );
            }
        }
    }

    private static void spawnBootFlake(ClientLevel level, Player player, BlockState blockState, RandomSource random) {
        double ox = (random.nextDouble() - 0.5) * 0.42;
        double oz = (random.nextDouble() - 0.5) * 0.42;
        double oy = 0.14 + random.nextDouble() * 0.24;
        level.addParticle(
                new BlockParticleOption(ParticleTypes.FALLING_DUST, blockState),
                player.getX() + ox,
                player.getY() + oy,
                player.getZ() + oz,
                0.0, 0.0, 0.0
        );
    }

    private static void spawnStormStaticSparks(
            ClientLevel level,
            Player player,
            float storm,
            boolean isLocalPlayer,
            RandomSource random
    ) {
        boolean firstPerson = isLocalPlayer && Minecraft.getInstance().options.getCameraType().isFirstPerson();

        // Helmet & pauldron electric snap
        if (random.nextFloat() < (0.16f + storm * 0.34f)) {
            double ox = (random.nextDouble() - 0.5) * 0.65;
            double oz = (random.nextDouble() - 0.5) * 0.65;
            double oy = player.getY() + (random.nextBoolean() ? 1.55 : 1.25) + random.nextDouble() * 0.25;
            level.addParticle(
                    ParticleTypes.ELECTRIC_SPARK,
                    player.getX() + ox, oy, player.getZ() + oz,
                    (random.nextDouble() - 0.5) * 0.08,
                    0.03 + random.nextDouble() * 0.06,
                    (random.nextDouble() - 0.5) * 0.08
            );
        }

        // Held metal weapon tip electric arc!
        ItemStack held = player.getMainHandItem();
        if (!held.isEmpty() && held.isDamageableItem() && random.nextFloat() < (0.22f + storm * 0.42f)) {
            int mainSide = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
            Vec3 pos = computeBladeWorldPoint(player, mainSide, firstPerson, random, true);
            level.addParticle(
                    ParticleTypes.ELECTRIC_SPARK,
                    pos.x, pos.y, pos.z,
                    (random.nextDouble() - 0.5) * 0.06,
                    0.02 + random.nextDouble() * 0.05,
                    (random.nextDouble() - 0.5) * 0.06
            );
        }
    }

    private static void spawnSleeveAndArmorDrips(ClientLevel level, Player player, float wetness, RandomSource random) {
        float bodyRad = player.yBodyRot * Mth.DEG_TO_RAD;
        double rightX = -Math.cos(bodyRad);
        double rightZ = -Math.sin(bodyRad);
        double forwardX = -Math.sin(bodyRad);
        double forwardZ = Math.cos(bodyRad);

        for (int side : new int[]{-1, 1}) {
            if (random.nextFloat() < (0.28f + wetness * 0.48f)) {
                double lateral = side * (0.36 + random.nextDouble() * 0.12);
                double forward = (random.nextDouble() - 0.35) * 0.16;
                double dropY = player.getY() + (player.isCrouching() ? 0.68 : 0.82) + random.nextDouble() * 0.32;

                level.addParticle(
                        ParticleTypes.FALLING_WATER,
                        player.getX() + rightX * lateral + forwardX * forward,
                        dropY,
                        player.getZ() + rightZ * lateral + forwardZ * forward,
                        0.0, -0.02, 0.0
                );
            }
        }

        if (random.nextFloat() < (0.16f + wetness * 0.30f)) {
            double ox = (random.nextDouble() - 0.5) * 0.52;
            double oz = (random.nextDouble() - 0.5) * 0.52;
            double oy = player.getY() + (random.nextBoolean() ? 1.42 : 0.72);
            level.addParticle(
                    ParticleTypes.FALLING_WATER,
                    player.getX() + ox, oy, player.getZ() + oz,
                    0.0, -0.02, 0.0
            );
        }
    }

    private static void spawnHeldWeaponDrips(
            ClientLevel level,
            Player player,
            float wetness,
            boolean isLocalPlayer,
            RandomSource random
    ) {
        ItemStack mainHand = player.getMainHandItem();
        ItemStack offHand = player.getOffhandItem();
        boolean mainWet = !mainHand.isEmpty() && mainHand.isDamageableItem();
        boolean offWet = !offHand.isEmpty() && offHand.isDamageableItem();
        if (!mainWet && !offWet) {
            return;
        }

        boolean firstPerson = isLocalPlayer && Minecraft.getInstance().options.getCameraType().isFirstPerson();
        int mainSide = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;

        if (mainWet && random.nextFloat() < (0.38f + wetness * 0.52f)) {
            Vec3 pos = computeBladeWorldPoint(player, mainSide, firstPerson, random, false);
            level.addParticle(ParticleTypes.FALLING_WATER, pos.x, pos.y, pos.z, 0.0, -0.025, 0.0);
        }
        if (offWet && random.nextFloat() < (0.30f + wetness * 0.42f)) {
            Vec3 pos = computeBladeWorldPoint(player, -mainSide, firstPerson, random, false);
            level.addParticle(ParticleTypes.FALLING_WATER, pos.x, pos.y, pos.z, 0.0, -0.025, 0.0);
        }
    }

    private static Vec3 computeBladeWorldPoint(
            Player player,
            int handSide,
            boolean firstPerson,
            RandomSource random,
            boolean nearTip
    ) {
        if (firstPerson) {
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getLookAngle().normalize();
            Vec3 worldUp = new Vec3(0.0, 1.0, 0.0);
            Vec3 right = look.cross(worldUp);
            if (right.lengthSqr() < 1e-4) {
                right = new Vec3(1.0, 0.0, 0.0);
            } else {
                right = right.normalize();
            }
            Vec3 camUp = right.cross(look).normalize();

            double alongBlade = nearTip ? (0.66 + random.nextDouble() * 0.22) : (0.52 + random.nextDouble() * 0.34);
            double sideOffset = handSide * (0.28 + random.nextDouble() * 0.12);
            double vertOffset = nearTip ? (-0.06 - random.nextDouble() * 0.12) : (-0.22 - random.nextDouble() * 0.14);

            return eye.add(look.scale(alongBlade))
                    .add(right.scale(sideOffset))
                    .add(camUp.scale(vertOffset));
        }

        float bodyRad = player.yBodyRot * Mth.DEG_TO_RAD;
        double rightX = -Math.cos(bodyRad);
        double rightZ = -Math.sin(bodyRad);
        double forwardX = -Math.sin(bodyRad);
        double forwardZ = Math.cos(bodyRad);

        double alongBlade = nearTip ? (0.58 + random.nextDouble() * 0.30) : (0.35 + random.nextDouble() * 0.45);
        double lateral = handSide * (0.38 + random.nextDouble() * 0.08);
        double dropY = player.getY() + (player.isCrouching() ? 0.72 : 0.92) + random.nextDouble() * 0.25;

        return new Vec3(
                player.getX() + rightX * lateral + forwardX * alongBlade,
                dropY,
                player.getZ() + rightZ * lateral + forwardZ * alongBlade
        );
    }

    private static boolean hasCriticalArmor(Player player) {
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack piece = player.getItemBySlot(slot);
            if (!piece.isEmpty() && piece.isDamageableItem()
                    && DurabilityStage.fromDamage(piece.getDamageValue(), piece.getMaxDamage()) == DurabilityStage.CRITICAL) {
                return true;
            }
        }
        return false;
    }

    private static void spawnCriticalArmorDamageSparks(ClientLevel level, Player player, RandomSource random) {
        for (int i = 0; i < 6; i++) {
            double vx = (random.nextDouble() - 0.5) * 0.20;
            double vy = 0.06 + random.nextDouble() * 0.14;
            double vz = (random.nextDouble() - 0.5) * 0.20;
            level.addParticle(
                    i < 2 ? ParticleTypes.LAVA : ParticleTypes.CRIT,
                    player.getX() + (random.nextDouble() - 0.5) * 0.55,
                    player.getY() + 0.75 + random.nextDouble() * 0.75,
                    player.getZ() + (random.nextDouble() - 0.5) * 0.55,
                    vx, vy, vz
            );
        }
    }

    /**
     * Spawns sharp warning sparks when hitting stone / hard blocks with a critically worn (&lt;15%) tool.
     */
    public static void spawnCriticalImpactSparks(ClientLevel level, BlockPos pos, Direction hitFace) {
        if (!GearWeatheringClient.config().enabled || !GearWeatheringClient.config().enableCriticalSparks) {
            return;
        }
        RandomSource random = level.getRandom();
        double cx = pos.getX() + 0.5 + hitFace.getStepX() * 0.54;
        double cy = pos.getY() + 0.5 + hitFace.getStepY() * 0.54;
        double cz = pos.getZ() + 0.5 + hitFace.getStepZ() * 0.54;

        int sparkCount = 3 + random.nextInt(4);
        for (int i = 0; i < sparkCount; i++) {
            double vx = hitFace.getStepX() * (0.08 + random.nextDouble() * 0.10) + (random.nextDouble() - 0.5) * 0.14;
            double vy = hitFace.getStepY() * (0.08 + random.nextDouble() * 0.10) + 0.06 + random.nextDouble() * 0.10;
            double vz = hitFace.getStepZ() * (0.08 + random.nextDouble() * 0.10) + (random.nextDouble() - 0.5) * 0.14;

            level.addParticle(
                    i == 0 ? ParticleTypes.LAVA : (random.nextBoolean() ? ParticleTypes.CRIT : ParticleTypes.FLAME),
                    cx + (random.nextDouble() - 0.5) * 0.25,
                    cy + (random.nextDouble() - 0.5) * 0.25,
                    cz + (random.nextDouble() - 0.5) * 0.25,
                    vx, vy, vz
            );
        }
    }

    /**
     * Spawns combat impact sparks when striking an entity with a critically worn (&lt;15%) weapon
     * or clashing steel against an armored foe.
     */
    public static void spawnCombatWeaponSparks(ClientLevel level, Entity target, boolean weaponCritical) {
        GearWeatheringConfig config = GearWeatheringClient.config();
        if (!config.enabled) {
            return;
        }
        boolean targetArmored = isArmoredTarget(target);
        boolean doCritical = weaponCritical && config.enableCriticalSparks;
        boolean doClash = targetArmored && config.enableCombatClashSparks;
        if (!doCritical && !doClash) {
            return;
        }

        RandomSource random = level.getRandom();
        double cx = target.getX();
        double cy = target.getY() + target.getBbHeight() * 0.58;
        double cz = target.getZ();

        if (doCritical) {
            for (int i = 0; i < 6; i++) {
                level.addParticle(
                        i < 2 ? ParticleTypes.LAVA : (i % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.CRIT),
                        cx + (random.nextDouble() - 0.5) * 0.40,
                        cy + (random.nextDouble() - 0.5) * 0.30,
                        cz + (random.nextDouble() - 0.5) * 0.40,
                        (random.nextDouble() - 0.5) * 0.22,
                        0.08 + random.nextDouble() * 0.14,
                        (random.nextDouble() - 0.5) * 0.22
                );
            }
        }

        if (doClash) {
            for (int i = 0; i < 5; i++) {
                level.addParticle(
                        i < 3 ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.CRIT,
                        cx + (random.nextDouble() - 0.5) * 0.35,
                        cy + (random.nextDouble() - 0.5) * 0.25,
                        cz + (random.nextDouble() - 0.5) * 0.35,
                        (random.nextDouble() - 0.5) * 0.24,
                        0.06 + random.nextDouble() * 0.16,
                        (random.nextDouble() - 0.5) * 0.24
                );
            }
        }
    }

    private static boolean isArmoredTarget(Entity target) {
        if (target instanceof IronGolem || target instanceof Shulker || target instanceof AbstractSkeleton) {
            return true;
        }
        if (target instanceof LivingEntity living) {
            return living.getArmorValue() >= 4;
        }
        return false;
    }

    /**
     * Spawns a dramatic burst of golden forge sparks when repairing gear on an anvil.
     */
    public static void spawnAnvilRepairBurst(ClientLevel level, Vec3 origin) {
        if (!GearWeatheringClient.config().enabled || !GearWeatheringClient.config().enableAnvilRepairSparks) {
            return;
        }
        RandomSource random = level.getRandom();

        for (int i = 0; i < 24; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double speed = 0.08 + random.nextDouble() * 0.17;
            double vx = Math.cos(angle) * speed;
            double vy = 0.11 + random.nextDouble() * 0.22;
            double vz = Math.sin(angle) * speed;

            var particle = switch (i % 4) {
                case 0 -> ParticleTypes.LAVA;
                case 1 -> ParticleTypes.FLAME;
                case 2 -> ParticleTypes.WAX_ON;
                default -> ParticleTypes.ELECTRIC_SPARK;
            };

            level.addParticle(
                    particle,
                    origin.x + (random.nextDouble() - 0.5) * 0.42,
                    origin.y + 0.08 + random.nextDouble() * 0.18,
                    origin.z + (random.nextDouble() - 0.5) * 0.42,
                    vx, vy, vz
            );
        }
    }
}
