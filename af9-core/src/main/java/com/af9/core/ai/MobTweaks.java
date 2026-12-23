package com.af9.core.ai;

import com.af9.core.AF9Config;
import com.af9.core.compat.MergedMods;
import com.af9.core.mixin.world.MobLookAccessor;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * Cheaper mobs: every mob that joins the server's world with vanilla's look control gets {@link FastLookControl}, and the behaviours the settings name are
 * taken away (none by default). Ported from AI Improvements by BuiltBrokenModding (MIT, licenses/AI-Improvements-MIT.txt), whose two dozen switches for
 * single behaviours are one list here.
 */
public final class MobTweaks {

    private MobTweaks() {}

    public static void init() {
        if (MergedMods.replaces(MergedMods.AI_IMPROVEMENTS)) MinecraftForge.EVENT_BUS.addListener(MobTweaks::onJoin);
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob mob)) return;
        if (AF9Config.MOB_FAST_LOOK.get()) {
            LookControl control = mob.getLookControl();
            // a look control of its own (dolphins, shulkers, mobs of other mods) stays
            if ((control == null || control.getClass() == LookControl.class) && !AF9Config.MOB_FAST_LOOK_EXCLUDED.get().contains(id(mob))) {
                ((MobLookAccessor) mob).af9$setLookControl(new FastLookControl(mob, control));
            }
        }
        List<? extends String> removed = AF9Config.MOB_REMOVED_GOALS.get();
        if (!removed.isEmpty()) removeGoals(mob, removed);
    }

    /** Entries look like {@code minecraft:squid=SquidFleeGoal} or, for every mob, {@code *=LookAtPlayerGoal}. */
    private static void removeGoals(Mob mob, List<? extends String> removed) {
        String id = id(mob);
        for (String entry : removed) {
            int equals = entry.indexOf('=');
            String who = entry.substring(0, equals);
            if (who.equals("*") || who.equals(id)) removeGoal(mob.goalSelector, entry.substring(equals + 1));
        }
    }

    private static void removeGoal(GoalSelector goals, String name) {
        for (Goal goal : goals.getAvailableGoals().stream().map(WrappedGoal::getGoal).filter(goal -> isNamed(goal.getClass(), name)).toList()) {
            goals.removeGoal(goal);// also ends it if it runs
        }
    }

    /** The goal's class or one it extends has this name: vanilla's mobs often use a small subclass of the general goal. */
    private static boolean isNamed(Class<?> type, String name) {
        for (; type != null && type != Goal.class; type = type.getSuperclass()) {
            if (type.getSimpleName().equals(name)) return true;
        }
        return false;
    }

    private static String id(Mob mob) {
        return String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(mob.getType()));
    }

    /** For the settings: whether an entry of the list of removed goals can be read. */
    public static boolean isGoalEntry(Object entry) {
        return entry instanceof String text && text.matches("(\\*|[a-z0-9_.-]+:[a-z0-9_./-]+)=\\w+");
    }
}
