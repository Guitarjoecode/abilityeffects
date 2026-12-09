package net.guitarjoe.abilityeffects.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.guitarjoe.abilityeffects.AbilityEffects;
import net.guitarjoe.abilityeffects.item.AbilityItems;
import net.guitarjoe.abilityeffects.limitedcrafting.TimesCraftedSavedData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.List;
import java.util.Objects;

import static net.guitarjoe.abilityeffects.gametest.AbilityEffectsClientGameTest.*;

@SuppressWarnings("UnstableApiUsage")
public class AbilityVoidTest {
    private static final Logger Logger = LogUtils.getLogger();

    public static void run(ClientGameTestContext context, TestSingleplayerContext singleplayer) {
        singleplayer.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            BlockPos spawn = SPAWN_POS;
            int bedrockY = level.getMinY();

            fill(
                    level,
                    new BlockPos(spawn.getX() - 10, bedrockY, spawn.getZ() - 10),
                    new BlockPos(spawn.getX() + 10, spawn.getY() - 1, spawn.getZ() + 10),
                    Blocks.AIR.defaultBlockState()
            );

            fill(
                    level,
                    new BlockPos(spawn.getX(), bedrockY + 1, spawn.getZ()),
                    new BlockPos(spawn.getX(), spawn.getY() - 1, spawn.getZ()),
                    Blocks.GRASS_BLOCK.defaultBlockState()
            );
        });
        logAbilityCrafted(singleplayer, "before crafting");

        context.waitTicks(40);

        craftAbility(context, singleplayer);

        logAbilityCrafted(singleplayer, "after first crafting");

        drop(context, 9);

        context.waitTicks(160);

        logAbilityCrafted(singleplayer, "after first drop");

        context.waitTicks(80);

        assertCraftingResetAfterVoid(singleplayer, 0);

        craftAbility(context, singleplayer);

        logAbilityCrafted(singleplayer, "after second crafting");

        drop(context, 9);

        context.waitTicks(160);

        assertCraftingResetAfterVoid(singleplayer, 0);

        logAbilityCrafted(singleplayer, "after second drop");
    }

    private static void craftAbility(ClientGameTestContext context, TestSingleplayerContext singleplayer) {
        BlockPos tablePos = SPAWN_POS.east();
        Identifier recipeId = Identifier.fromNamespaceAndPath(AbilityEffects.MOD_ID, "speed_ability_item");

        singleplayer.getServer().runOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();

            server.overworld().setBlockAndUpdate(tablePos, Blocks.CRAFTING_TABLE.defaultBlockState());

            player.getInventory().add(Items.RABBIT_FOOT.getDefaultInstance().copyWithCount(4));
            player.getInventory().add(Items.SUGAR.getDefaultInstance().copyWithCount(1));
            for (int i = 0; i < 4; i++) {
                player.getInventory().add(Items.DIAMOND_BOOTS.getDefaultInstance());
            }

            player.containerMenu.broadcastChanges();

            server.getRecipeManager()
                    .byKey(ResourceKey.create(Registries.RECIPE, recipeId))
                    .ifPresent(recipe -> player.awardRecipes(List.of(recipe)));
        });

        context.waitTicks(2);

        context.runOnClient(client -> {
            LocalPlayer player = Objects.requireNonNull(client.player);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(tablePos), Direction.UP, tablePos, false);
            Objects.requireNonNull(client.gameMode).useItemOn(player, InteractionHand.MAIN_HAND, hit);
        });

        context.waitTicks(5);

        context.runOnClient(client -> {
            LocalPlayer player = Objects.requireNonNull(client.player);
            AbstractContainerMenu menu = player.containerMenu;

            Objects.requireNonNull(client.gameMode);

            int rabbitSlot = findSlot(menu, Items.RABBIT_FOOT);
            client.gameMode.handleContainerInput(menu.containerId, rabbitSlot, 0, ContainerInput.PICKUP, player);
            for (int targetSlot : new int[]{1, 3, 7, 9}) {
                client.gameMode.handleContainerInput(menu.containerId, targetSlot, 1, ContainerInput.PICKUP, player);
            }

            int sugarSlot = findSlot(menu, Items.SUGAR);
            client.gameMode.handleContainerInput(menu.containerId, sugarSlot, 0, ContainerInput.PICKUP, player);
            client.gameMode.handleContainerInput(menu.containerId, 5, 0, ContainerInput.PICKUP, player);

            for (int targetSlot : new int[]{2, 4, 6, 8}) {
                int bootsSlot = findSlot(menu, Items.DIAMOND_BOOTS);
                client.gameMode.handleContainerInput(menu.containerId, bootsSlot, 0, ContainerInput.PICKUP, player);
                client.gameMode.handleContainerInput(menu.containerId, targetSlot, 0, ContainerInput.PICKUP, player);
            }
        });

        context.waitTicks(5);

        context.runOnClient(client -> {
            LocalPlayer player = Objects.requireNonNull(client.player);
            AbstractContainerMenu menu = player.containerMenu;

            Objects.requireNonNull(client.gameMode).handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, player);
        });

        context.waitTicks(2);
        context.getInput().pressKey(InputConstants.KEY_E);
        context.waitTicks(2);

        singleplayer.getServer().runOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            Item expectedItem = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(AbilityEffects.MOD_ID, "speed_ability_item"));

            if (player.getInventory().countItem(expectedItem) == 0) {
                throw new AssertionError("CraftingTest failed");
            }
        });
    }

    private static int findSlot(AbstractContainerMenu menu, Item item) {
        for (int i = 10; i < menu.slots.size(); i++) {
            if (menu.slots.get(i).getItem().is(item)) {
                return i;
            }
        }
        return -1;
    }

    private static void logAbilityCrafted(TestSingleplayerContext singleplayer, String message) {
        String id = BuiltInRegistries.ITEM.getKey(AbilityItems.SPEED_ABILITY_ITEM).toString();
        singleplayer.getServer().runOnServer(server -> {
            int count = TimesCraftedSavedData.get(server.overworld()).map.getOrDefault(id, 0);
            Logger.info("Ability Crafted: {}, {}", count, message);
        });
    }

    private static void assertCraftingResetAfterVoid(TestSingleplayerContext singleplayer, int expectedCount) {
        singleplayer.getServer().runOnServer(server -> {
            String id = BuiltInRegistries.ITEM.getKey(AbilityItems.SPEED_ABILITY_ITEM).toString();
            int count = TimesCraftedSavedData.get(server.overworld()).map.get(id);
            if (count > expectedCount) {
                throw new AssertionError("Failed to decrement global crafting counter after throwing ability item in void");
            }
        });
    }
}
