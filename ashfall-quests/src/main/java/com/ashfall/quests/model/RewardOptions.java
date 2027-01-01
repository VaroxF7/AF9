package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

/**
 * Reward settings that do not depend on the reward type.
 *
 * @param autoClaim            how the reward is claimed once the quest is complete
 * @param ignoreRewardBlocking claimable even while the team's rewards are blocked
 * @param onlyOne              item rewards only: skipped if the player already has the item
 */
public record RewardOptions(
        AutoClaim autoClaim,
        @Nullable QuestIcon icon,
        boolean ignoreRewardBlocking,
        boolean onlyOne
) {
    public static final RewardOptions DEFAULT = new RewardOptions(AutoClaim.DISABLED, null, false, false);

    public enum AutoClaim {
        /** The player clicks the reward. */
        DISABLED,
        /** Claimed on completion, with a notification. */
        ENABLED,
        /** Claimed on completion without a notification. */
        NO_TOAST,
        /** Claimed on completion, and the reward is not shown in the quest. */
        INVISIBLE;

        @Nullable
        public static AutoClaim byName(String name) {
            return switch (name.toLowerCase(java.util.Locale.ROOT)) {
                case "disabled" -> DISABLED;
                case "enabled" -> ENABLED;
                case "no_toast" -> NO_TOAST;
                case "invisible" -> INVISIBLE;
                default -> null;
            };
        }
    }
}
