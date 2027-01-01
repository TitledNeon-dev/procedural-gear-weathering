package dev.titledneon.gearweathering.mixin;

import dev.titledneon.gearweathering.effects.WeatheringParticleEffects;
import dev.titledneon.gearweathering.state.DurabilityStage;
import dev.titledneon.gearweathering.state.WeatheringTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Unique
    private int gearWeathering$sparkCooldownTicks;

    @Inject(method = "startDestroyBlock", at = @At("HEAD"))
    private void gearWeathering$onStartDestroyBlock(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        gearWeathering$maybeSpawnCriticalSparks(pos, direction, true);
    }

    @Inject(method = "continueDestroyBlock", at = @At("HEAD"))
    private void gearWeathering$onContinueDestroyBlock(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        gearWeathering$maybeSpawnCriticalSparks(pos, direction, false);
    }

    @Inject(method = "attack", at = @At("HEAD"))
    private void gearWeathering$onAttackEntity(Player player, Entity target, CallbackInfo ci) {
        ClientLevel level = this.minecraft.level;
        if (level == null || player == null || target == null) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !held.isDamageableItem()) {
            return;
        }
        boolean critical = DurabilityStage.fromDamage(held.getDamageValue(), held.getMaxDamage()) == DurabilityStage.CRITICAL;
        WeatheringParticleEffects.spawnCombatWeaponSparks(level, target, critical);
    }

    @Inject(method = "handleInventoryMouseClick", at = @At("HEAD"))
    private void gearWeathering$onInventoryClick(
            int containerId,
            int slotId,
            int mouseButton,
            ClickType clickType,
            Player player,
            CallbackInfo ci
    ) {
        if (!(player.containerMenu instanceof AnvilMenu anvilMenu) || slotId != AnvilMenu.RESULT_SLOT) {
            return;
        }
        ItemStack input = anvilMenu.getSlot(AnvilMenu.INPUT_SLOT).getItem();
        ItemStack result = anvilMenu.getSlot(AnvilMenu.RESULT_SLOT).getItem();
        if (input.isEmpty() || result.isEmpty() || !input.isDamageableItem()) {
            return;
        }
        // Trigger forge spark burst off the real nearby anvil + freshly-forged golden sheen!
        if (result.getDamageValue() < input.getDamageValue()) {
            ClientLevel level = this.minecraft.level;
            if (level != null) {
                Vec3 origin = gearWeathering$findNearbyAnvilTop(level, player);
                WeatheringParticleEffects.spawnAnvilRepairBurst(level, origin);
                WeatheringTracker.getOrCreate(player.getUUID()).triggerRepairFlash();
            }
        }
    }

    @Unique
    private static Vec3 gearWeathering$findNearbyAnvilTop(ClientLevel level, Player player) {
        BlockPos center = player.blockPosition();
        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;
        BlockPos.MutableBlockPos scan = new BlockPos.MutableBlockPos();

        for (int dy = -2; dy <= 3; dy++) {
            for (int dz = -5; dz <= 5; dz++) {
                for (int dx = -5; dx <= 5; dx++) {
                    scan.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (level.getBlockState(scan).getBlock() instanceof AnvilBlock) {
                        double distSq = scan.distToCenterSqr(player.getX(), player.getEyeY(), player.getZ());
                        if (distSq < bestDistSq) {
                            bestDistSq = distSq;
                            best = scan.immutable();
                        }
                    }
                }
            }
        }
        if (best != null) {
            return new Vec3(best.getX() + 0.5, best.getY() + 1.04, best.getZ() + 0.5);
        }
        return player.getEyePosition().add(player.getLookAngle().scale(1.15));
    }

    @Unique
    private void gearWeathering$maybeSpawnCriticalSparks(BlockPos pos, Direction direction, boolean immediate) {
        ClientLevel level = this.minecraft.level;
        Player player = this.minecraft.player;
        if (level == null || player == null) {
            return;
        }
        if (!immediate) {
            if (this.gearWeathering$sparkCooldownTicks > 0) {
                this.gearWeathering$sparkCooldownTicks--;
                return;
            }
            this.gearWeathering$sparkCooldownTicks = 3;
        } else {
            this.gearWeathering$sparkCooldownTicks = 3;
        }

        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !held.isDamageableItem()) {
            return;
        }
        DurabilityStage stage = DurabilityStage.fromDamage(held.getDamageValue(), held.getMaxDamage());
        if (stage != DurabilityStage.CRITICAL) {
            return;
        }

        BlockState blockState = level.getBlockState(pos);
        boolean isHardBlock = blockState.is(BlockTags.MINEABLE_WITH_PICKAXE)
                || blockState.requiresCorrectToolForDrops()
                || blockState.getDestroySpeed(level, pos) >= 1.5f;
        if (isHardBlock) {
            WeatheringParticleEffects.spawnCriticalImpactSparks(level, pos, direction);
        }
    }
}
