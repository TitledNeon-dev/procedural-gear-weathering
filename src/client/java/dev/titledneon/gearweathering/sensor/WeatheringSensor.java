package dev.titledneon.gearweathering.sensor;

import dev.titledneon.gearweathering.state.GearWeatheringState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Locale;

/**
 * Reads environmental weathering signals directly from already-loaded client chunks ({@link ClientLevel}).
 * Zero server-side mod requirement and zero per-tick BlockPos allocations.
 */
public final class WeatheringSensor {
    private static final int HEAT_SCAN_RADIUS = 4;
    private static final double LIGHTNING_SURGE_RADIUS_SQ = 26.0 * 26.0;
    private static final BlockPos.MutableBlockPos SCRATCH_POS = new BlockPos.MutableBlockPos();

    private WeatheringSensor() {
    }

    public static EnvironmentSample sample(ClientLevel level, Player player, GearWeatheringState state) {
        int px = player.getBlockX();
        int py = player.getBlockY();
        int pz = player.getBlockZ();

        BlockPos.MutableBlockPos feetPos = SCRATCH_POS.set(px, py, pz);
        Holder<Biome> biomeHolder = level.getBiome(feetPos);
        Biome biome = biomeHolder.value();
        int seaLevel = level.getSeaLevel();

        // Check sky/precipitation at head height
        BlockPos headPos = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
        boolean canSeeSky = level.canSeeSky(headPos);
        boolean rainingGlobally = level.isRaining();
        boolean thunderingGlobally = level.isThundering();
        Biome.Precipitation precip = biome.getPrecipitationAt(headPos, seaLevel);

        boolean inSnowfall = rainingGlobally && canSeeSky && precip == Biome.Precipitation.SNOW;
        boolean inRain = rainingGlobally && canSeeSky && precip == Biome.Precipitation.RAIN;
        boolean inThunderstorm = thunderingGlobally && canSeeSky && (inRain || precip == Biome.Precipitation.NONE);
        boolean inColdBiome = biome.coldEnoughToSnow(headPos, seaLevel);

        // Nearby active lightning bolt surge check (also catches Channeling tridents & summoned lightning)
        boolean nearbyLightning = false;
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof LightningBolt && entity.distanceToSqr(player) <= LIGHTNING_SURGE_RADIUS_SQ) {
                nearbyLightning = true;
                break;
            }
        }

        // Distinguish ground snow (coats boots/ankles only) from powder snow immersion (freezes whole body)
        BlockState atFeet = level.getBlockState(feetPos);
        BlockState atBody = level.getBlockState(SCRATCH_POS.set(px, py + 1, pz));
        BlockState belowFeet = level.getBlockState(SCRATCH_POS.set(px, py - 1, pz));

        boolean inPowderSnow = player.getTicksFrozen() > 20
                || atFeet.is(Blocks.POWDER_SNOW)
                || atBody.is(Blocks.POWDER_SNOW);

        boolean walkingOnSnow = atFeet.is(Blocks.SNOW)
                || belowFeet.is(Blocks.SNOW_BLOCK)
                || belowFeet.is(Blocks.POWDER_SNOW)
                || belowFeet.is(Blocks.SNOW)
                || belowFeet.is(Blocks.ICE)
                || belowFeet.is(Blocks.PACKED_ICE)
                || belowFeet.is(Blocks.BLUE_ICE);

        // Swamp / mud contact
        boolean isSwampBiome = isSwampLikeBiome(biomeHolder);
        boolean mudBlock = isMudLikeBlock(belowFeet) || isMudLikeBlock(atFeet);
        boolean inSwampOrMud = mudBlock || (isSwampBiome && player.onGround() && isSoftGround(belowFeet));

        // Desert & Badlands sand / red dust contact
        boolean isRedSandBlock = isRedSandBlock(belowFeet) || isRedSandBlock(atFeet);
        boolean isGoldenSandBlock = isGoldenSandBlock(belowFeet) || isGoldenSandBlock(atFeet);
        boolean isBadlandsBiome = isBadlandsLikeBiome(biomeHolder);
        boolean isDesertBiome = isDesertLikeBiome(biomeHolder);
        boolean inRedSandZone = isRedSandBlock || (isBadlandsBiome && !isGoldenSandBlock);
        boolean inSandOrDust = isRedSandBlock
                || isGoldenSandBlock
                || ((isDesertBiome || isBadlandsBiome) && player.onGround() && isDryTerrainBlock(belowFeet));

        boolean movingOnGround = player.onGround() && isMovingHorizontally(player);

        // Water, Nether & Combat pulses
        boolean inWater = player.isInWater();
        boolean inNether = level.dimension().equals(Level.NETHER);
        boolean tookDamagePulse = state.detectDamagePulse(player.hurtTime);
        boolean startedSwingPulse = state.detectSwingPulse(player.swinging);
        boolean combatActive = tookDamagePulse || startedSwingPulse;

        // Heat sources in a small radius around the player (campfires, lit furnaces, fire, lava)
        float heatStrength = 0.0f;
        boolean onFireOrNearLava = player.isOnFire() || player.isInLava();

        for (int dy = -1; dy <= 2; dy++) {
            for (int dz = -HEAT_SCAN_RADIUS; dz <= HEAT_SCAN_RADIUS; dz++) {
                for (int dx = -HEAT_SCAN_RADIUS; dx <= HEAT_SCAN_RADIUS; dx++) {
                    int distSq = dx * dx + dy * dy + dz * dz;
                    if (distSq > HEAT_SCAN_RADIUS * HEAT_SCAN_RADIUS) {
                        continue;
                    }
                    BlockState bs = level.getBlockState(SCRATCH_POS.set(px + dx, py + dy, pz + dz));
                    float blockHeat = heatWeight(bs);
                    if (blockHeat > 0.0f) {
                        float falloff = 1.0f - (float) Math.sqrt(distSq) / (HEAT_SCAN_RADIUS + 0.5f);
                        heatStrength = Math.max(heatStrength, blockHeat * falloff);
                        if (distSq <= 4 && (bs.is(Blocks.LAVA) || bs.is(Blocks.FIRE) || bs.is(Blocks.SOUL_FIRE))) {
                            onFireOrNearLava = true;
                        }
                    }
                }
            }
        }

        // Sunlight exposure (for 100% durability pristine metallic glint)
        float sunlightExposure = computeSunlightExposure(level, headPos, inNether);

        return new EnvironmentSample(
                inSnowfall,
                inColdBiome,
                walkingOnSnow,
                inPowderSnow,
                heatStrength,
                inRain,
                inThunderstorm,
                nearbyLightning,
                inWater,
                inSwampOrMud,
                inSandOrDust,
                inRedSandZone,
                movingOnGround,
                inNether,
                combatActive,
                tookDamagePulse,
                onFireOrNearLava,
                sunlightExposure
        );
    }

    private static float heatWeight(BlockState state) {
        if (state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)) {
            return state.hasProperty(CampfireBlock.LIT) && state.getValue(CampfireBlock.LIT) ? 1.0f : 0.0f;
        }
        if (state.getBlock() instanceof AbstractFurnaceBlock) {
            return state.hasProperty(AbstractFurnaceBlock.LIT) && state.getValue(AbstractFurnaceBlock.LIT) ? 0.90f : 0.0f;
        }
        if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) {
            return 1.0f;
        }
        if (state.is(Blocks.LAVA) || state.is(Blocks.LAVA_CAULDRON)) {
            return 1.15f;
        }
        if (state.is(Blocks.MAGMA_BLOCK)) {
            return 0.65f;
        }
        return 0.0f;
    }

    private static boolean isSwampLikeBiome(Holder<Biome> biomeHolder) {
        if (biomeHolder.is(Biomes.SWAMP) || biomeHolder.is(Biomes.MANGROVE_SWAMP)) {
            return true;
        }
        return biomeHolder.unwrapKey()
                .map(key -> {
                    String path = key.identifier().getPath().toLowerCase(Locale.ROOT);
                    return path.contains("swamp")
                            || path.contains("marsh")
                            || path.contains("bog")
                            || path.contains("mire")
                            || path.contains("bayou")
                            || path.contains("wetland");
                })
                .orElse(false);
    }

    private static boolean isDesertLikeBiome(Holder<Biome> biomeHolder) {
        if (biomeHolder.is(Biomes.DESERT) || biomeHolder.is(Biomes.BEACH)) {
            return true;
        }
        return biomeHolder.unwrapKey()
                .map(key -> {
                    String path = key.identifier().getPath().toLowerCase(Locale.ROOT);
                    return path.contains("desert") || path.contains("dune") || path.contains("beach") || path.contains("wasteland");
                })
                .orElse(false);
    }

    private static boolean isBadlandsLikeBiome(Holder<Biome> biomeHolder) {
        if (biomeHolder.is(Biomes.BADLANDS) || biomeHolder.is(Biomes.ERODED_BADLANDS) || biomeHolder.is(Biomes.WOODED_BADLANDS)) {
            return true;
        }
        return biomeHolder.unwrapKey()
                .map(key -> {
                    String path = key.identifier().getPath().toLowerCase(Locale.ROOT);
                    return path.contains("badlands") || path.contains("mesa") || path.contains("canyon") || path.contains("red_desert");
                })
                .orElse(false);
    }

    private static boolean isMudLikeBlock(BlockState state) {
        return state.is(Blocks.MUD)
                || state.is(Blocks.MUDDY_MANGROVE_ROOTS)
                || state.is(Blocks.PODZOL)
                || state.is(Blocks.SOUL_SOIL)
                || state.is(Blocks.CLAY);
    }

    private static boolean isGoldenSandBlock(BlockState state) {
        return state.is(Blocks.SAND)
                || state.is(Blocks.SUSPICIOUS_SAND)
                || state.is(Blocks.SANDSTONE)
                || state.is(Blocks.SMOOTH_SANDSTONE);
    }

    private static boolean isRedSandBlock(BlockState state) {
        return state.is(Blocks.RED_SAND)
                || state.is(Blocks.RED_SANDSTONE)
                || state.is(Blocks.TERRACOTTA)
                || state.is(Blocks.ORANGE_TERRACOTTA)
                || state.is(Blocks.RED_TERRACOTTA)
                || state.is(Blocks.YELLOW_TERRACOTTA)
                || state.is(Blocks.BROWN_TERRACOTTA);
    }

    private static boolean isDryTerrainBlock(BlockState state) {
        return isGoldenSandBlock(state)
                || isRedSandBlock(state)
                || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.DIRT)
                || state.is(Blocks.GRAVEL);
    }

    private static boolean isSoftGround(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.DIRT)
                || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.ROOTED_DIRT)
                || state.is(Blocks.MOSS_BLOCK)
                || state.is(Blocks.DIRT_PATH)
                || state.is(Blocks.FARMLAND);
    }

    private static boolean isMovingHorizontally(Player player) {
        double dx = player.getX() - player.xo;
        double dz = player.getZ() - player.zo;
        return (dx * dx + dz * dz) > 0.0004 || player.getDeltaMovement().horizontalDistanceSqr() > 0.0004;
    }

    private static float computeSunlightExposure(ClientLevel level, BlockPos headPos, boolean inNether) {
        if (inNether || level.dimension().equals(Level.END)) {
            return 0.0f;
        }
        int skyLight = level.getBrightness(LightLayer.SKY, headPos);
        if (skyLight <= 4) {
            return 0.0f;
        }
        long timeOfDay = Math.floorMod(level.getDayTime(), 24000L);
        if (timeOfDay > 13000L && timeOfDay < 23200L) {
            return 0.0f;
        }
        float dayFactor;
        if (timeOfDay <= 13000L) {
            float distFromNoon = Math.abs(timeOfDay - 6000L) / 7000.0f;
            dayFactor = Math.max(0.20f, 1.0f - distFromNoon * 0.80f);
        } else {
            dayFactor = 0.28f;
        }
        float skyFactor = skyLight / 15.0f;
        float rainAttenuation = 1.0f - level.getRainLevel(1.0f) * 0.78f;
        return Math.max(0.0f, Math.min(1.0f, skyFactor * dayFactor * rainAttenuation));
    }
}
