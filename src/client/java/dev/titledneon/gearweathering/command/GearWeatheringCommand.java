package dev.titledneon.gearweathering.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.titledneon.gearweathering.GearWeatheringClient;
import dev.titledneon.gearweathering.config.GearWeatheringConfig;
import dev.titledneon.gearweathering.render.ProceduralTextureManager;
import dev.titledneon.gearweathering.state.DebugWeatheringOverrides;
import dev.titledneon.gearweathering.state.GearWeatheringState;
import dev.titledneon.gearweathering.state.WeatheringTracker;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/**
 * Client-only {@code /gearweathering} (alias {@code /gw}) command for inspecting
 * live weathering state, toggling effects, reloading config, and previewing elements on demand.
 */
public final class GearWeatheringCommand {
    private GearWeatheringCommand() {
    }

    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(buildRoot("gearweathering"));
        dispatcher.register(buildRoot("gw"));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> buildRoot(String name) {
        return ClientCommandManager.literal(name)
                .then(ClientCommandManager.literal("status").executes(ctx -> showStatus(ctx.getSource())))
                .then(ClientCommandManager.literal("reload").executes(ctx -> reloadMod(ctx.getSource())))
                .then(ClientCommandManager.literal("preview")
                        .then(ClientCommandManager.literal("clear").executes(ctx -> {
                            DebugWeatheringOverrides.clearAll();
                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Preview overrides cleared.").withStyle(ChatFormatting.GREEN));
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("frost")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setFrost(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Frost preview set to " + pct + "%.").withStyle(ChatFormatting.AQUA));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("mud")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setMud(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Mud preview set to " + pct + "%.").withStyle(ChatFormatting.GOLD));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("ash")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setAsh(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Nether ash/ember preview set to " + pct + "%.").withStyle(ChatFormatting.RED));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("sunlight")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setSunlight(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Sunlight glint preview set to " + pct + "%.").withStyle(ChatFormatting.YELLOW));
                                            return 1;
                                        }))))
                .then(ClientCommandManager.literal("toggle")
                        .then(toggleFlag("all"))
                        .then(toggleFlag("frost"))
                        .then(toggleFlag("mud"))
                        .then(toggleFlag("ash"))
                        .then(toggleFlag("wear"))
                        .then(toggleFlag("glint"))
                        .then(toggleFlag("particles"))
                        .then(toggleFlag("sparks")));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> toggleFlag(String flag) {
        return ClientCommandManager.literal(flag).executes(ctx -> {
            GearWeatheringConfig cfg = GearWeatheringClient.config();
            boolean newValue;
            switch (flag) {
                case "all" -> { cfg.enabled = !cfg.enabled; newValue = cfg.enabled; }
                case "frost" -> { cfg.enableFrost = !cfg.enableFrost; newValue = cfg.enableFrost; }
                case "mud" -> { cfg.enableMud = !cfg.enableMud; newValue = cfg.enableMud; }
                case "ash" -> { cfg.enableNetherAsh = !cfg.enableNetherAsh; newValue = cfg.enableNetherAsh; }
                case "wear" -> { cfg.enablePhysicalWear = !cfg.enablePhysicalWear; newValue = cfg.enablePhysicalWear; }
                case "glint" -> { cfg.enablePristineGlint = !cfg.enablePristineGlint; newValue = cfg.enablePristineGlint; }
                case "particles" -> { cfg.enableWeatheringParticles = !cfg.enableWeatheringParticles; newValue = cfg.enableWeatheringParticles; }
                case "sparks" -> {
                    cfg.enableCriticalSparks = !cfg.enableCriticalSparks;
                    cfg.enableAnvilRepairSparks = cfg.enableCriticalSparks;
                    newValue = cfg.enableCriticalSparks;
                }
                default -> { return 0; }
            }
            cfg.save();
            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] " + flag + " = " + (newValue ? "ON" : "OFF"))
                    .withStyle(newValue ? ChatFormatting.GREEN : ChatFormatting.GRAY));
            return 1;
        });
    }

    private static int showStatus(FabricClientCommandSource source) {
        Player player = Minecraft.getInstance().player;
        GearWeatheringState state = player != null ? WeatheringTracker.getOrCreate(player.getUUID()) : new GearWeatheringState();

        int frostPct = Math.round(DebugWeatheringOverrides.effectiveFrost(state) * 100.0f);
        int mudPct = Math.round(DebugWeatheringOverrides.effectiveMud(state) * 100.0f);
        int ashPct = Math.round(DebugWeatheringOverrides.effectiveAsh(state) * 100.0f);
        int sunPct = Math.round(DebugWeatheringOverrides.effectiveSunlight(state) * 100.0f);

        source.sendFeedback(Component.literal(String.format(
                "[GearWeathering] Enabled=%s | Frost=%d%% | Mud=%d%% | Ash=%d%% | Sun=%d%% | Cache=%d items, %d armor%s",
                GearWeatheringClient.config().enabled ? "ON" : "OFF",
                frostPct, mudPct, ashPct, sunPct,
                ProceduralTextureManager.cachedItemTextureCount(),
                ProceduralTextureManager.cachedArmorTextureCount(),
                DebugWeatheringOverrides.hasAnyOverride() ? " (PREVIEW OVERRIDE ACTIVE)" : ""
        )).withStyle(ChatFormatting.AQUA));
        return 1;
    }

    private static int reloadMod(FabricClientCommandSource source) {
        GearWeatheringClient.reloadConfig();
        ProceduralTextureManager.clearAll();
        source.sendFeedback(Component.literal("[GearWeathering] Config reloaded and procedural texture cache cleared.")
                .withStyle(ChatFormatting.GREEN));
        return 1;
    }
}
