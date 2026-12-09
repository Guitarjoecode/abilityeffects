package net.guitarjoe.abilityeffects.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.guitarjoe.abilityeffects.ability.Ability;
import net.guitarjoe.abilityeffects.attachment.AttachmentTypes;
import net.guitarjoe.abilityeffects.attachment.handler.AbilityHandler;
import net.guitarjoe.abilityeffects.limitedcrafting.TimesCraftedSavedData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

@SuppressWarnings("UnstableApiUsage")
public class AbilityEffectsClientGameTest implements FabricClientGameTest {
    static final int GRASS_Y = -61;
    static final int PLAYER_Y = GRASS_Y + 1;
    static final BlockPos SPAWN_POS = new BlockPos(0, PLAYER_Y, 0);

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext singleplayer = context.worldBuilder().adjustSettings(settings -> {
            settings.setDifficulty(Difficulty.NORMAL);
            settings.getGameRules().set(GameRules.RANDOM_TICK_SPEED, 0, null);
            settings.getGameRules().set(GameRules.IMMEDIATE_RESPAWN, true, null);
            settings.getGameRules().set(GameRules.SPAWN_MONSTERS, false, null);

        }).create()) {
            singleplayer.getClientLevel().waitForChunksRender();
            context.runOnClient(client -> {
                client.setScreen(null);
                Objects.requireNonNull(client.player).setDeltaMovement(Vec3.ZERO);
            });
            context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
            context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            singleplayer.getServer().runOnServer(server -> {
                ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
                ServerLevel level = server.overworld();
                if (player.containerMenu != player.inventoryMenu) {
                    player.closeContainer();
                }
                player.stopRiding();
                player.stopFallFlying();
                player.setGameMode(GameType.SURVIVAL);
                teleport(level, player, Vec3.atBottomCenterOf(SPAWN_POS), 0, 0);
                player.removeAllEffects();
                player.setHealth(player.getMaxHealth());
                player.getFoodData().setFoodLevel(20);
                player.setAirSupply(player.getMaxAirSupply());
                player.clearFire();
                player.setExperienceLevels(0);
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    player.setItemSlot(slot, ItemStack.EMPTY);
                }

                fill(level, SPAWN_POS.offset(-16, 0, -16), SPAWN_POS.offset(16, 16, 16), Blocks.AIR.defaultBlockState());
                fill(level, new BlockPos(-16, GRASS_Y - 2, -16), new BlockPos(16, GRASS_Y - 1, 16), Blocks.DIRT.defaultBlockState());
                fill(level, new BlockPos(-16, GRASS_Y, -16), new BlockPos(16, GRASS_Y, 16), Blocks.GRASS_BLOCK.defaultBlockState());

                List<Entity> entities = new ArrayList<>();
                level.getAllEntities().forEach(entities::add);
                for (Entity entity : entities) {
                    if (!(entity instanceof Player)) {
                        entity.remove(Entity.RemovalReason.DISCARDED);
                    }
                }
            });
            clearInventory(singleplayer);
            context.waitTick();

            singleplayer.getServer().runOnServer(server -> {
                ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
                ServerLevel level = server.overworld();
                Set<Ability> activeAbilities = player.getAttached(AttachmentTypes.ACTIVE_ABILITIES);
                if (activeAbilities != null) {
                    for (Ability ability : activeAbilities) {
                        AbilityHandler.toggleAbility(ability, player, false);
                    }
                }

                TimesCraftedSavedData savedData = TimesCraftedSavedData.get(level);
                savedData.map.clear();
                savedData.setDirty();
            });

            AbilityVoidTest.run(context, singleplayer);
        }
    }

    static void clearInventory(TestSingleplayerContext singleplayerContext) {
        singleplayerContext.getServer().runOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            Inventory inventory = player.getInventory();
            inventory.clearContent();
            inventory.setSelectedSlot(0);
            player.containerMenu.broadcastChanges();
            player.inventoryMenu.slotsChanged(inventory);
        });
    }

    static void give(TestSingleplayerContext singleplayerContext, ItemLike item) {
        give(singleplayerContext, item, 1);
    }

    static void give(TestSingleplayerContext singleplayerContext, ItemLike item, int count) {
        give(singleplayerContext, new ItemStack(item, count));
    }

    static void give(TestSingleplayerContext singleplayerContext, ItemStack stack) {
        singleplayerContext.getServer().runOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            int remaining = stack.getCount();
            while (remaining > 0) {
                int size = Math.min(stack.getMaxStackSize(), remaining);
                remaining -= size;
                ItemStack toAdd = stack.copyWithCount(size);
                if (!player.getInventory().add(toAdd) || !toAdd.isEmpty()) {
                    throw new IllegalStateException("Not enough inventory space to give " + stack);
                }
            }
            player.containerMenu.broadcastChanges();
        });
    }

    static void equip(TestSingleplayerContext singleplayerContext, EquipmentSlot slot, ItemStack stack) {
        singleplayerContext.getServer().runOnServer(server -> server.getPlayerList().getPlayers().getFirst().setItemSlot(slot, stack));
    }

    static void setBlock(TestSingleplayerContext singleplayerContext, BlockPos pos, Block block) {
        setBlock(singleplayerContext, pos, block.defaultBlockState());
    }

    static void setBlock(TestSingleplayerContext singleplayerContext, BlockPos pos, BlockState state) {
        singleplayerContext.getServer().runOnServer(server -> fill(server.overworld(), pos, pos, state));
    }

    static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState state) {
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            level.setBlockAndUpdate(pos, state);
        }
    }

    static void teleport(TestSingleplayerContext singleplayerContext, Vec3 pos) {
        singleplayerContext.getServer().runOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            teleport(player.level(), player, pos, player.getYRot(), player.getXRot());
        });
    }

    static void teleport(TestSingleplayerContext singleplayerContext, ResourceKey<Level> dimension, Vec3 pos) {
        singleplayerContext.getServer().runOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            teleport(Objects.requireNonNull(server.getLevel(dimension)), player, pos, player.getYRot(), player.getXRot());
        });
    }

    static void teleport(ServerLevel level, Entity entity, Vec3 pos, float yRot, float xRot) {
        if (!entity.teleportTo(level, pos.x, pos.y, pos.z, Set.of(), Mth.wrapDegrees(yRot), Mth.wrapDegrees(xRot), true)) {
            throw new IllegalStateException("Failed to teleport " + entity);
        }
    }

    static void drop(ClientGameTestContext context, int hotbarSlot) {
        context.runOnClient(client -> {
            LocalPlayer player = Objects.requireNonNull(client.player);
            player.getInventory().setSelectedSlot(hotbarSlot - 1);
        });

        context.waitTick();

        context.runOnClient(client -> {
            LocalPlayer player = Objects.requireNonNull(client.player);
            player.drop(true);
        });
    }

    static void addAbility(ServerPlayer player, Ability ability) {
        AbilityHandler.toggleAbility(ability, player, true);
    }

    static void assertTrue(boolean condition, Supplier<String> message) {
        if (!condition) {
            throw new AssertionError(message.get());
        }
    }

    static void assertEquals(Object expected, Object actual, Supplier<String> message) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(message.get());
        }
    }
}
