package com.ashfall.core.starter;

import com.ashfall.core.AshfallConfig;
import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * The starter kit of a player who joins a world for the first time (docs/starter-kit.md): a fully charged Advanced
 * Prospector (HV), a Steel Mining Hammer (3 x 3), Quark's Forgotten Hat on the head, the starter guide (a Patchouli
 * book, data/ashfall/patchouli_books/starter_guide) and 0 to 23 dried kelp. {@code /ashfall starterkit [player]} gives it again.
 */
@EventBusSubscriber(modid = AshfallCore.MOD_ID)
public final class StarterKit {

    private static final String GIVEN = "ashfall_starter_kit_given";
    private static final String GUIDE = "ashfall:starter_guide";

    private StarterKit() {}

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!AshfallConfig.STARTER_KIT.get()) return;
        CompoundTag persisted = player.getPersistentData().getCompoundOrEmpty(Player.PERSISTED_NBT_TAG);
        if (persisted.getBooleanOr(GIVEN, false)) return;
        // marked either way: only ever offered on the first join
        persisted.putBoolean(GIVEN, true);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        boolean newPlayer = player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) == 0;
        if (!newPlayer || player.isSpectator()) return;
        give(player);
    }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ashfall").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("starterkit")
                        .executes(context -> run(context.getSource(), context.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> run(context.getSource(),
                                        EntityArgument.getPlayer(context, "player"))))));
    }

    private static int run(CommandSourceStack source, ServerPlayer player) {
        give(player);
        source.sendSuccess(() -> Component.translatable("ashfall.starter_kit.given", player.getDisplayName()), true);
        return 1;
    }

    /** The whole kit: the hat is worn (kept in the inventory when the head is taken), the rest goes to the inventory. */
    public static void give(ServerPlayer player) {
        ItemStack prospector = stack("gtceu:prospector.hv");
        charge(prospector);
        give(player, prospector);
        give(player, stack("gtceu:steel_mining_hammer"));

        ItemStack hat = stack("quark:forgotten_hat");
        if (!hat.isEmpty()) {
            if (player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) player.setItemSlot(EquipmentSlot.HEAD, hat);
            else give(player, hat);
        }

        ItemStack guide = stack("patchouli:guide_book");
        if (!guide.isEmpty()) {
            @SuppressWarnings("unchecked")
            var book = (net.minecraft.core.component.DataComponentType<Identifier>) BuiltInRegistries.DATA_COMPONENT_TYPE
                    .getValue(Identifier.parse("patchouli:book"));
            if (book != null) guide.set(book, Identifier.parse(GUIDE));
            give(player, guide);
        }

        int kelp = player.getRandom().nextInt(24);
        if (kelp > 0) {
            ItemStack dried = stack("minecraft:dried_kelp");
            dried.setCount(kelp);
            give(player, dried);
        }
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!player.getInventory().add(stack)) player.handleExtraItemsCreatedOnUse(stack);
    }

    private static ItemStack stack(String id) {
        Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            if (net.neoforged.fml.ModList.get().isLoaded(Identifier.parse(id).getNamespace())) {
                AshfallCore.LOGGER.warn("Starter kit: item {} does not exist, left out", id);
            } else {
                AshfallCore.LOGGER.info("Starter kit: item {} is left out, its mod is not in this pack", id);
            }
            return ItemStack.EMPTY;
        }
        return new ItemStack(item);
    }

    /** Fills the item's battery. */
    private static void charge(ItemStack stack) {
        if (stack.isEmpty()) return;
        var electric = GTCapabilityHelper.getElectricItem(stack);
        if (electric != null) electric.charge(electric.getMaxCharge(), electric.getTier(), true, false);
    }
}
