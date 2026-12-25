package dev.titledneon.gearweathering.effects;

import dev.titledneon.gearweathering.GearWeatheringClient;
import dev.titledneon.gearweathering.state.DebugWeatheringOverrides;
import dev.titledneon.gearweathering.state.GearWeatheringState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Pure client-side particle feedback for environmental weathering and physical wear:
 * melting frost/snow steam, real water droplets dripping off sleeves, shoulders, and held swords/tools,
 * mud wash droplets, 30s smoldering Nether embers, critical durability mining sparks,
 * and anvil repair forge bursts.
 */
public final class WeatheringParticleEffects {
    private WeatheringParticleEffects() {
    }

    public static void tickPlayerParticles(ClientLevel level, Player player, GearWeatheringState state, boolean isLocalPlayer) {
        if (!GearWeatheringClient.config().enableWeatheringParticles) {
            return;
        }
        RandomSource random = level.getRandom();
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();

        // 1. Melting frost / boot snow / rapid campfire drying steam
        boolean steaming = (GearWeatheringClient.config().enableFrost && state.isFrostMeltingRapidly())
                || (GearWeatheringClient.config().enableRainWetness && state.isDryingRapidly());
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
        }

        // 2. Real water droplets dripping off BOTH sleeves/cuffs AND off the held sword/tool!
        float wetness = isLocalPlayer ? DebugWeatheringOverrides.effectiveWetness(state) : state.wetnessLevel();
        if (GearWeatheringClient.config().enableRainWetness && wetness > 0.18f && !player.isInWater()) {
            spawnSleeveAndArmorDrips(level, player, wetness, random);
            spawnHeldWeaponDrips(level, player, wetness, isLocalPlayer, random);
        }

        // 3. Mud washing off in river or rain
        if (GearWeatheringClient.config().enableMud && state.isMudWashingOff() && random.nextFloat() < 0.65f) {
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

        // 4. Smoldering Nether ash and glowing embers (30 seconds after Nether combat)
        float ashLevel = isLocalPlayer ? DebugWeatheringOverrides.effectiveAsh(state) : state.ashEmberLevel();
        if (GearWeatheringClient.config().enableNetherAsh && ashLevel > 0.06f) {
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

    /**
     * Spawns water droplets dripping directly off the player's left & right sleeve cuffs,
     * pauldrons, and lower chestplate hem using the player's body rotation.
     */
    private static void spawnSleeveAndArmorDrips(ClientLevel level, Player player, float wetness, RandomSource random) {
        float bodyRad = player.yBodyRot * Mth.DEG_TO_RAD;
        // Perpendicular right vector in horizontal XZ plane from player's body yaw
        double rightX = -Math.cos(bodyRad);
        double rightZ = -Math.sin(bodyRad);
        double forwardX = -Math.sin(bodyRad);
        double forwardZ = Math.cos(bodyRad);

        // Drip from left and right sleeve cuffs (y ~ 0.82..1.08 above feet)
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

        // Occasional drip off helmet brow / chestplate hem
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

    /**
     * Spawns water droplets dripping directly off a wet held sword, pickaxe, axe, or tool
     * in BOTH first-person (right along the visible blade!) and third-person view.
     */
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
            spawnSingleBladeDrip(level, player, mainSide, firstPerson, random);
        }
        if (offWet && random.nextFloat() < (0.30f + wetness * 0.42f)) {
            spawnSingleBladeDrip(level, player, -mainSide, firstPerson, random);
        }
    }

    private static void spawnSingleBladeDrip(
            ClientLevel level,
            Player player,
            int handSide,
            boolean firstPerson,
            RandomSource random
    ) {
        Vec3 pos;
        if (firstPerson) {
            // Place droplet right along the lower edge of the held first-person blade!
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

            double alongBlade = 0.52 + random.nextDouble() * 0.34; // forward along the blade
            double sideOffset = handSide * (0.28 + random.nextDouble() * 0.12);
            double vertOffset = -0.22 - random.nextDouble() * 0.14;

            pos = eye.add(look.scale(alongBlade))
                    .add(right.scale(sideOffset))
                    .add(camUp.scale(vertOffset));
        } else {
            // Third-person held hand & blade tip projection from player's body orientation
            float bodyRad = player.yBodyRot * Mth.DEG_TO_RAD;
            double rightX = -Math.cos(bodyRad);
            double rightZ = -Math.sin(bodyRad);
            double forwardX = -Math.sin(bodyRad);
            double forwardZ = Math.cos(bodyRad);

            double alongBlade = 0.35 + random.nextDouble() * 0.45;
            double lateral = handSide * (0.38 + random.nextDouble() * 0.08);
            double dropY = player.getY() + (player.isCrouching() ? 0.72 : 0.92) + random.nextDouble() * 0.25;

            pos = new Vec3(
                    player.getX() + rightX * lateral + forwardX * alongBlade,
                    dropY,
                    player.getZ() + rightZ * lateral + forwardZ * alongBlade
            );
        }

        level.addParticle(ParticleTypes.FALLING_WATER, pos.x, pos.y, pos.z, 0.0, -0.025, 0.0);
    }

    /**
     * Spawns sharp warning sparks when hitting stone / hard blocks with a critically worn (<15%) tool.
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
     * Spawns a dramatic burst of golden forge sparks when repairing gear on an anvil.
     */
    public static void spawnAnvilRepairBurst(ClientLevel level, Vec3 origin) {
        if (!GearWeatheringClient.config().enabled || !GearWeatheringClient.config().enableAnvilRepairSparks) {
            return;
        }
        RandomSource random = level.getRandom();

        for (int i = 0; i < 22; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double speed = 0.08 + random.nextDouble() * 0.16;
            double vx = Math.cos(angle) * speed;
            double vy = 0.10 + random.nextDouble() * 0.20;
            double vz = Math.sin(angle) * speed;

            var particle = switch (i % 4) {
                case 0 -> ParticleTypes.LAVA;
                case 1 -> ParticleTypes.FLAME;
                case 2 -> ParticleTypes.WAX_ON;
                default -> ParticleTypes.ELECTRIC_SPARK;
            };

            level.addParticle(
                    particle,
                    origin.x + (random.nextDouble() - 0.5) * 0.45,
                    origin.y + 0.15 + random.nextDouble() * 0.25,
                    origin.z + (random.nextDouble() - 0.5) * 0.45,
                    vx, vy, vz
            );
        }
    }
}
