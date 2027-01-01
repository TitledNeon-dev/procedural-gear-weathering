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
import dev.titledneon.gearweathering.ui.GearWeatheringConfigScreen;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/**
 * Client-only {@code /gearweathering} (alias {@code /gw}) command for inspecting live weathering state,
 * opening the native config screen, toggling effects, reloading config, and previewing elements on demand.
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
                .then(ClientCommandManager.literal("config").executes(ctx -> openConfigScreen()))
                .then(ClientCommandManager.literal("ui").executes(ctx -> openConfigScreen()))
                .then(ClientCommandManager.literal("menu").executes(ctx -> openConfigScreen()))
                .then(ClientCommandManager.literal("reload").executes(ctx -> reloadMod(ctx.getSource())))
                .then(ClientCommandManager.literal("preview")
                        .then(ClientCommandManager.literal("clear").executes(ctx -> {
                            DebugWeatheringOverrides.clearAll();
                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Предпросмотр сброшен — включён живой расчёт из чанка.").withStyle(ChatFormatting.GREEN));
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("frost")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setFrost(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Метельный иней (плечи/шлем/оружие): " + pct + "%.").withStyle(ChatFormatting.AQUA));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("bootsnow")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setBootSnow(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Снег на сапогах/ногах: " + pct + "%.").withStyle(ChatFormatting.WHITE));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("rain")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setWetness(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Мокрое снаряжение / капли дождя: " + pct + "%.").withStyle(ChatFormatting.BLUE));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("wet")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setWetness(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Мокрое снаряжение / капли дождя: " + pct + "%.").withStyle(ChatFormatting.BLUE));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("mud")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setMud(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Грязь на сапогах и ногах: " + pct + "%.").withStyle(ChatFormatting.GOLD));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("sand")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setSand(pct / 100.0f, false);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Песчаная пыль пустыни: " + pct + "%.").withStyle(ChatFormatting.YELLOW));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("redsand")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setSand(pct / 100.0f, true);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Красная пыль пустошей (Badlands): " + pct + "%.").withStyle(ChatFormatting.GOLD));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("ash")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setAsh(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Пепел и светящиеся угли Незера: " + pct + "%.").withStyle(ChatFormatting.RED));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("storm")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setStorm(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal("[GearWeathering] Грозовой статический заряд на металле: " + pct + "%.").withStyle(ChatFormatting.AQUA));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("sunlight")
                                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> {
                                            int pct = IntegerArgumentType.getInteger(ctx, "percent");
                                            DebugWeatheringOverrides.setSunlight(pct / 100.0f);
                                            ctx.getSource().sendFeedback(Component.literal(
                                                    "[GearWeathering] Солнечный блик: " + pct + "% (вспышка на 100% целых вещах и броне)."
                                            ).withStyle(ChatFormatting.YELLOW));
                                            return 1;
                                        }))))
                .then(ClientCommandManager.literal("toggle")
                        .then(toggleFlag("all"))
                        .then(toggleFlag("frost"))
                        .then(toggleFlag("rain"))
                        .then(toggleFlag("mud"))
                        .then(toggleFlag("sand"))
                        .then(toggleFlag("ash"))
                        .then(toggleFlag("storm"))
                        .then(toggleFlag("wear"))
                        .then(toggleFlag("glint"))
                        .then(toggleFlag("particles"))
                        .then(toggleFlag("sparks"))
                        .then(toggleFlag("clash"))
                        .then(toggleFlag("sounds")));
    }

    private static int openConfigScreen() {
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> client.setScreen(new GearWeatheringConfigScreen(null)));
        return 1;
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> toggleFlag(String flag) {
        return ClientCommandManager.literal(flag).executes(ctx -> {
            GearWeatheringConfig cfg = GearWeatheringClient.config();
            boolean newValue;
            switch (flag) {
                case "all" -> { cfg.enabled = !cfg.enabled; newValue = cfg.enabled; }
                case "frost" -> { cfg.enableFrost = !cfg.enableFrost; newValue = cfg.enableFrost; }
                case "rain" -> { cfg.enableRainWetness = !cfg.enableRainWetness; newValue = cfg.enableRainWetness; }
                case "mud" -> { cfg.enableMud = !cfg.enableMud; newValue = cfg.enableMud; }
                case "sand" -> { cfg.enableSand = !cfg.enableSand; newValue = cfg.enableSand; }
                case "ash" -> { cfg.enableNetherAsh = !cfg.enableNetherAsh; newValue = cfg.enableNetherAsh; }
                case "storm" -> { cfg.enableThunderStatic = !cfg.enableThunderStatic; newValue = cfg.enableThunderStatic; }
                case "wear" -> { cfg.enablePhysicalWear = !cfg.enablePhysicalWear; newValue = cfg.enablePhysicalWear; }
                case "glint" -> { cfg.enablePristineGlint = !cfg.enablePristineGlint; newValue = cfg.enablePristineGlint; }
                case "particles" -> { cfg.enableWeatheringParticles = !cfg.enableWeatheringParticles; newValue = cfg.enableWeatheringParticles; }
                case "sparks" -> {
                    cfg.enableCriticalSparks = !cfg.enableCriticalSparks;
                    cfg.enableAnvilRepairSparks = cfg.enableCriticalSparks;
                    newValue = cfg.enableCriticalSparks;
                }
                case "clash" -> { cfg.enableCombatClashSparks = !cfg.enableCombatClashSparks; newValue = cfg.enableCombatClashSparks; }
                case "sounds" -> { cfg.enableAmbientSounds = !cfg.enableAmbientSounds; newValue = cfg.enableAmbientSounds; }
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
        int bootSnowPct = Math.round(DebugWeatheringOverrides.effectiveBootSnow(state) * 100.0f);
        int wetPct = Math.round(DebugWeatheringOverrides.effectiveWetness(state) * 100.0f);
        int mudPct = Math.round(DebugWeatheringOverrides.effectiveMud(state) * 100.0f);
        int sandPct = Math.round(DebugWeatheringOverrides.effectiveSand(state) * 100.0f);
        int ashPct = Math.round(DebugWeatheringOverrides.effectiveAsh(state) * 100.0f);
        int stormPct = Math.round(DebugWeatheringOverrides.effectiveStorm(state) * 100.0f);
        int sunPct = Math.round(DebugWeatheringOverrides.effectiveSunlight(state) * 100.0f);

        source.sendFeedback(Component.literal(String.format(
                "[GearWeathering] %s | Frost=%d%% | Snow=%d%% | Rain=%d%% | Mud=%d%% | Sand=%d%% | Ash=%d%% | Storm=%d%% | Sun=%d%% | Cache=%d/%d%s",
                GearWeatheringClient.config().enabled ? "ON" : "OFF",
                frostPct, bootSnowPct, wetPct, mudPct, sandPct, ashPct, stormPct, sunPct,
                ProceduralTextureManager.cachedItemTextureCount(),
                ProceduralTextureManager.cachedArmorTextureCount(),
                DebugWeatheringOverrides.hasAnyOverride() ? " (PREVIEW)" : ""
        )).withStyle(ChatFormatting.AQUA));
        return 1;
    }

    private static int reloadMod(FabricClientCommandSource source) {
        GearWeatheringClient.reloadConfig();
        ProceduralTextureManager.clearAll();
        source.sendFeedback(Component.literal("[GearWeathering] Конфиг перезагружен, кэш процедурных текстур очищен.")
                .withStyle(ChatFormatting.GREEN));
        return 1;
    }
}
