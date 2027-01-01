package com.ashfall.quests.neoforge;

import com.ashfall.quests.AshfallQuests;
import com.ashfall.quests.engine.QuestProgressEngine.GrantedReward;
import com.ashfall.quests.model.ChapterDefinition;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestReward;
import com.ashfall.quests.model.RawData;
import com.ashfall.quests.network.RewardNoticePayload;
import com.ashfall.quests.team.QuestTeam;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Hands claimed rewards to a player.
 */
final class RewardGiver {

    private RewardGiver() {
    }

    /** @param notify whether the player is told what they got */
    static void give(ServerPlayer player, List<GrantedReward> grants, boolean notify) {
        for (GrantedReward grant : grants) {
            switch (grant) {
                case GrantedReward.Items items -> giveItems(player, items, notify);
                case GrantedReward.Xp xp -> {
                    if (xp.xpPoints() > 0) {
                        player.giveExperiencePoints(xp.xpPoints());
                        notice(player, notify, new ItemStack(Items.EXPERIENCE_BOTTLE),
                                Component.translatable("gui.ashfall_quests.reward.xp", xp.xpPoints()));
                    }
                    if (xp.xpLevels() > 0) {
                        player.giveExperienceLevels(xp.xpLevels());
                        notice(player, notify, new ItemStack(Items.EXPERIENCE_BOTTLE),
                                Component.translatable("gui.ashfall_quests.reward.xp_levels", xp.xpLevels()));
                    }
                }
                case GrantedReward.Action action -> act(player, action.reward(), action.quest(), notify);
            }
        }
    }

    private static void notice(ServerPlayer player, boolean notify, ItemStack icon, Component text) {
        if (notify) {
            PacketDistributor.sendToPlayer(player, new RewardNoticePayload(icon, text));
        }
    }

    private static void giveItems(ServerPlayer player, GrantedReward.Items grant, boolean notify) {
        ItemStack sample = GameItems.stack(grant.itemId(), grant.components(), 1, player.registryAccess());
        if (sample.isEmpty()) {
            if (!grant.itemId().equals("minecraft:air")) {
                AshfallQuests.LOGGER.warn("Quest reward item {} does not exist, {} got nothing",
                        grant.itemId(), player.getGameProfile().name());
            }
            return;
        }
        if (grant.onlyOne() && has(player.getInventory(), sample)) {
            return;
        }
        for (int remaining = grant.count(); remaining > 0; ) {
            int batch = Math.min(remaining, sample.getMaxStackSize());
            remaining -= batch;
            ItemStack stack = sample.copyWithCount(batch);
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false, Prediction.SERVER_ONLY);
            }
        }
        notice(player, notify, sample, Component.literal(grant.count() + "x ").append(sample.getHoverName()));
    }

    private static boolean has(Inventory inventory, ItemStack wanted) {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (ItemStack.isSameItem(inventory.getItem(slot), wanted)) {
                return true;
            }
        }
        return false;
    }

    private static void act(ServerPlayer player, QuestReward.ActionReward reward, QuestDefinition quest,
                            boolean notify) {
        Map<String, Object> data = reward.data();
        switch (reward.type()) {
            case "command" -> runCommand(player, data, quest);
            case "gamestage" -> {
                String stage = RawData.string(data, "stage", "");
                if (RawData.bool(data, "remove", false)) {
                    player.removeTag(stage);
                } else {
                    player.addTag(stage);
                }
            }
            case "advancement" -> grantAdvancement(player, data);
            case "toast" -> notice(player, true, new ItemStack(Items.BOOK),
                    Component.literal(RawData.string(data, "description",
                            reward.title() == null ? quest.displayTitle() : reward.title())));
            default -> AshfallQuests.LOGGER.warn("Quest reward {} has the unknown type '{}', {} got nothing",
                    reward.id(), reward.type(), player.getGameProfile().name());
        }
    }

    private static void grantAdvancement(ServerPlayer player, Map<String, Object> data) {
        Identifier id = Identifier.tryParse(RawData.string(data, "advancement", ""));
        AdvancementHolder advancement = id == null ? null : player.level().getServer().getAdvancements().get(id);
        if (advancement == null) {
            return;
        }
        String criterion = RawData.string(data, "criterion", "");
        if (!criterion.isEmpty()) {
            player.getAdvancements().award(advancement, criterion);
            return;
        }
        AdvancementProgress progress = player.getAdvancements().getOrStartProgress(advancement);
        for (String remaining : progress.getRemainingCriteria()) {
            player.getAdvancements().award(advancement, remaining);
        }
    }

    private static void runCommand(ServerPlayer player, Map<String, Object> data, QuestDefinition quest) {
        String command = RawData.string(data, "command", "");
        for (Map.Entry<String, String> value : commandValues(player, quest).entrySet()) {
            command = command.replace("{" + value.getKey() + "}", value.getValue());
        }
        // player_command is from Minecraft 1.16, elevate_perms from 1.20, permission_level from 1.21.
        boolean asServer = data.containsKey("player_command") && !RawData.bool(data, "player_command", true);
        int level = (int) RawData.integer(data, "permission_level",
                asServer || RawData.bool(data, "elevate_perms", false) ? 2 : 0);
        CommandSourceStack source = player.createCommandSourceStack();
        if (level > 0) {
            // Not withMaximumPermission: joining two level sets gives the lower level in 26.4.
            PermissionSet own = source.permissions();
            PermissionSet raised = LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level));
            source = source.withPermission(permission ->
                    own.hasPermission(permission) || raised.hasPermission(permission));
        }
        if (RawData.bool(data, "silent", false)) {
            source = source.withSuppressedOutput();
        }
        player.level().getServer().getCommands().performPrefixedCommand(source, command);
        String feedback = RawData.string(data, "feedback_message", "");
        if (!feedback.isEmpty()) {
            player.sendSystemMessage(Component.translatable(feedback));
        }
    }

    private static Map<String, String> commandValues(ServerPlayer player, QuestDefinition quest) {
        UUID playerId = player.getUUID();
        QuestTeam team = AshfallQuestsServerRuntime.teams()
                .ensureSoloTeam(playerId, player.getGameProfile().name());
        ChapterDefinition chapter = AshfallQuestsServerRuntime.book().ownerChapter(quest.id());
        long online = team.members().stream()
                .filter(id -> player.level().getServer().getPlayerList().getPlayer(id) != null).count();
        String longId = team.teamId().toString();
        return Map.ofEntries(
                Map.entry("p", player.getGameProfile().name()),
                Map.entry("x", String.valueOf(player.getBlockX())),
                Map.entry("y", String.valueOf(player.getBlockY())),
                Map.entry("z", String.valueOf(player.getBlockZ())),
                Map.entry("quest", quest.id()),
                Map.entry("chapter", chapter == null ? "" : chapter.id()),
                Map.entry("team", team.name()),
                Map.entry("team_id", team.name()),
                Map.entry("long_team_id", longId),
                Map.entry("member_count", String.valueOf(team.members().size())),
                Map.entry("online_member_count", String.valueOf(online))
        );
    }
}
