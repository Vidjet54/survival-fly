package com.example.survivalfly;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.BlockState;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class SurvivalFlyMod implements ModInitializer {
    public static final String MOD_ID = "survivalfly";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    // Players who explicitly disabled survival flight using /fly
    private static final Set<UUID> DISABLED_PLAYERS = new HashSet<>();
    // Players who explicitly disabled block breaking while flying using /flybreak
    private static final Set<UUID> BREAK_DISABLED_PLAYERS = new HashSet<>();
    private static int tickCounter = 0;

    @Override
    public void onInitialize() {
        LOGGER.info("Survival Fly initialized for Minecraft 1.21.1");

        // Grant flight when joining the server or singleplayer world
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            server.execute(() -> updateFlight(handler.getPlayer()));
        });

        // Re-apply flight after respawn (e.g. death or leaving the End)
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            updateFlight(newPlayer);
        });

        // Re-apply flight when switching dimensions
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
            updateFlight(player);
        });

        // Keep flight ability synced, spawn particles, and break blocks while flying
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            tickCounter++;
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                if (!player.isCreative() && !player.isSpectator()) {
                    boolean shouldAllow = !DISABLED_PLAYERS.contains(player.getUuid());
                    if (player.getAbilities().allowFlying != shouldAllow) {
                        applyFlightState(player, shouldAllow);
                    }

                    if (player.getAbilities().flying && !player.isFallFlying()) {
                        // Break blocks in the player's path while flying
                        if (!BREAK_DISABLED_PLAYERS.contains(player.getUuid())) {
                            breakBlocksAroundFlyingPlayer(player);
                        }

                        // Spawn flight trail particles visible to all nearby players
                        if (tickCounter % 2 == 0) {
                            spawnFlightParticles(player);
                        }
                    }
                }
            }
        });

        // Register /fly and /flybreak toggle commands (usable by any player, no OP required)
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(CommandManager.literal("fly")
                .executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayerOrThrow();
                    if (player.isCreative() || player.isSpectator()) {
                        player.sendMessage(Text.translatable("command.survivalfly.creative_notice"), true);
                        return 1;
                    }

                    UUID uuid = player.getUuid();
                    if (DISABLED_PLAYERS.contains(uuid)) {
                        DISABLED_PLAYERS.remove(uuid);
                        applyFlightState(player, true);
                        player.sendMessage(Text.translatable("command.survivalfly.enabled"), true);
                    } else {
                        DISABLED_PLAYERS.add(uuid);
                        applyFlightState(player, false);
                        player.sendMessage(Text.translatable("command.survivalfly.disabled"), true);
                    }
                    return 1;
                })
            );

            dispatcher.register(CommandManager.literal("flybreak")
                .executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayerOrThrow();
                    UUID uuid = player.getUuid();
                    if (BREAK_DISABLED_PLAYERS.contains(uuid)) {
                        BREAK_DISABLED_PLAYERS.remove(uuid);
                        player.sendMessage(Text.translatable("command.survivalfly.break_enabled"), true);
                    } else {
                        BREAK_DISABLED_PLAYERS.add(uuid);
                        player.sendMessage(Text.translatable("command.survivalfly.break_disabled"), true);
                    }
                    return 1;
                })
            );
        });
    }

    private static void breakBlocksAroundFlyingPlayer(ServerPlayerEntity player) {
        Vec3d velocity = player.getVelocity();
        double horizontalSpeed = velocity.horizontalLength();
        double verticalSpeed = Math.abs(velocity.y);

        // Only break blocks when actively moving in the air
        if (horizontalSpeed < 0.04 && verticalSpeed < 0.04) {
            return;
        }

        ServerWorld world = player.getServerWorld();
        Box box = player.getBoundingBox().expand(0.45, 0.2, 0.45);

        // Extend slightly in the movement direction so you smash through blocks smoothly
        if (horizontalSpeed > 0.04 || verticalSpeed > 0.04) {
            Vec3d lookAhead = velocity.multiply(2.0);
            box = box.stretch(lookAhead.x, lookAhead.y, lookAhead.z);
        }

        int minX = MathHelper.floor(box.minX);
        int minY = MathHelper.floor(box.minY);
        int minZ = MathHelper.floor(box.minZ);
        int maxX = MathHelper.floor(box.maxX);
        int maxY = MathHelper.floor(box.maxY);
        int maxZ = MathHelper.floor(box.maxZ);

        // Avoid breaking the floor immediately underneath unless moving downward
        if (velocity.y >= -0.05) {
            minY = Math.max(minY, player.getBlockY());
        }

        BlockPos.Mutable mutable = new BlockPos.Mutable();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    mutable.set(x, y, z);
                    BlockState state = world.getBlockState(mutable);
                    if (state.isAir() || !state.getFluidState().isEmpty()) {
                        continue;
                    }
                    // Skip unbreakable blocks such as bedrock, barriers, portal frames
                    if (state.getHardness(world, mutable) < 0.0F) {
                        continue;
                    }
                    world.breakBlock(mutable, true, player);
                }
            }
        }
    }

    private static void spawnFlightParticles(ServerPlayerEntity player) {
        ServerWorld world = player.getServerWorld();
        Vec3d velocity = player.getVelocity();
        double horizontalSpeed = velocity.horizontalLength();

        if (horizontalSpeed > 0.12) {
            world.spawnParticles(
                ParticleTypes.CLOUD,
                player.getX() - velocity.x * 1.5,
                player.getY() + 0.15,
                player.getZ() - velocity.z * 1.5,
                2,
                0.15, 0.08, 0.15,
                0.01
            );
            if (tickCounter % 4 == 0) {
                world.spawnParticles(
                    ParticleTypes.END_ROD,
                    player.getX(),
                    player.getY() + 0.25,
                    player.getZ(),
                    1,
                    0.2, 0.1, 0.2,
                    0.005
                );
            }
        } else {
            world.spawnParticles(
                ParticleTypes.CLOUD,
                player.getX(),
                player.getY() + 0.05,
                player.getZ(),
                1,
                0.18, 0.03, 0.18,
                0.002
            );
        }
    }

    private static void updateFlight(ServerPlayerEntity player) {
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        boolean shouldAllow = !DISABLED_PLAYERS.contains(player.getUuid());
        applyFlightState(player, shouldAllow);
    }

    private static void applyFlightState(ServerPlayerEntity player, boolean allow) {
        player.getAbilities().allowFlying = allow;
        if (!allow && player.getAbilities().flying) {
            player.getAbilities().flying = false;
        }
        player.sendAbilitiesUpdate();
    }
}
