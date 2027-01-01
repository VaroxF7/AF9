package com.ashfall.quests.neoforge;

import com.ashfall.quests.engine.QuestProgressEngine;
import com.ashfall.quests.engine.QuestProgressEngine.InventoryItemView;
import com.ashfall.quests.model.QuestTask;
import com.ashfall.quests.model.QuestTask.WorldTask;
import com.ashfall.quests.model.RawData;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.CriterionProgress;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Looks at one player for the tasks that complete by themselves: items carried, places, advancements, statistics,
 * things looked at. Everything is checked rarely and only for tasks that are open.
 */
final class PlayerWatcher {

    private static final int WORLD_INTERVAL = 20;

    private final ServerPlayer player;
    private int ticks;
    private long nextInventoryCheck;
    private int inventoryFingerprint;
    private boolean inventoryDirty = true;
    private List<WorldTask> observations = List.of();
    private final Map<String, Long> observedTicks = new HashMap<>();

    PlayerWatcher(ServerPlayer player) {
        this.player = player;
    }

    ServerPlayer player() {
        return player;
    }

    /** Checks the inventory again even if it has not changed, because other tasks may be open now. */
    void recheckInventory() {
        inventoryDirty = true;
    }

    void tick(QuestProgressEngine engine) {
        ticks++;
        if (ticks >= nextInventoryCheck) {
            nextInventoryCheck = ticks + engine.book().settings().detectionDelay();
            checkInventory(engine);
        }
        if (ticks % WORLD_INTERVAL == 0) {
            checkWorld(engine);
        }
        if (!observations.isEmpty()) {
            checkObservations(engine);
        }
    }

    private void checkInventory(QuestProgressEngine engine) {
        Inventory inventory = player.getInventory();
        int fingerprint = 1;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            fingerprint = fingerprint * 31 + (stack.isEmpty() ? 0
                    : ItemStack.hashItemAndComponents(stack) * 31 + stack.getCount());
        }
        if (!inventoryDirty && fingerprint == inventoryFingerprint) {
            return;
        }
        inventoryDirty = false;
        inventoryFingerprint = fingerprint;
        List<InventoryItemView> items = new ArrayList<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty()) {
                items.add(GameItems.view(slot, stack, player.registryAccess()));
            }
        }
        engine.evaluateInventory(player.getUUID(), items);
    }

    private void checkWorld(QuestProgressEngine engine) {
        List<WorldTask> watched = new ArrayList<>();
        for (QuestTask task : engine.openTasks(player.getUUID(), QuestTask.class)) {
            switch (task) {
                case QuestTask.AdvancementTask advancement -> {
                    if (hasAdvancement(advancement)) {
                        engine.raiseProgress(player.getUUID(), task, 1L);
                    }
                }
                case QuestTask.DimensionTask dimension -> {
                    if (isIn(dimension.dimensionId())) {
                        engine.raiseProgress(player.getUUID(), task, 1L);
                    }
                }
                case QuestTask.CustomTask custom -> AshfallQuestsServerRuntime.evaluateCustomTask(player, custom);
                case WorldTask world when world.kind() == WorldTask.Kind.OBSERVATION -> watched.add(world);
                case WorldTask world -> engine.raiseProgress(player.getUUID(), task, measure(world));
                default -> {
                }
            }
        }
        observations = watched;
        observedTicks.keySet().retainAll(watched.stream().map(WorldTask::id).toList());
    }

    private boolean isIn(String dimension) {
        return player.level().dimension().identifier().toString().equals(dimension);
    }

    private boolean hasAdvancement(QuestTask.AdvancementTask task) {
        Identifier id = Identifier.tryParse(task.advancementId());
        AdvancementHolder advancement = id == null ? null : player.level().getServer().getAdvancements().get(id);
        if (advancement == null) {
            return false;
        }
        AdvancementProgress progress = player.getAdvancements().getOrStartProgress(advancement);
        if (task.criterion() == null || task.criterion().isEmpty()) {
            return progress.isDone();
        }
        CriterionProgress criterion = progress.getCriterion(task.criterion());
        return criterion != null && criterion.isDone();
    }

    /** How far the player is with a task that can simply be read off. */
    private long measure(WorldTask task) {
        ServerLevel level = player.level();
        BlockPos pos = player.blockPosition();
        return switch (task.kind()) {
            case STAT -> {
                Identifier id = Identifier.tryParse(task.target());
                yield id != null && BuiltInRegistries.CUSTOM_STAT.containsKey(id)
                        ? player.getStats().getValue(Stats.CUSTOM.get(BuiltInRegistries.CUSTOM_STAT.getValue(id))) : 0L;
            }
            case STAGE -> player.entityTags().contains(task.target()) ? 1L : 0L;
            case BIOME -> !player.isSpectator() && is(level.getBiome(pos), Registries.BIOME, task.target()) ? 1L : 0L;
            case STRUCTURE -> !player.isSpectator() && isInStructure(level, pos, task.target()) ? 1L : 0L;
            case LOCATION -> !player.isSpectator() && isAt(task, pos) ? 1L : 0L;
            default -> 0L;
        };
    }

    private static <T> boolean is(Holder<T> holder, ResourceKey<? extends Registry<T>> registry, String target) {
        Identifier id = Identifier.tryParse(target.startsWith("#") ? target.substring(1) : target);
        return id != null && (target.startsWith("#") ? holder.is(TagKey.create(registry, id)) : holder.is(id));
    }

    private static boolean isInStructure(ServerLevel level, BlockPos pos, String target) {
        Identifier id = Identifier.tryParse(target.startsWith("#") ? target.substring(1) : target);
        if (id == null || !level.isLoaded(pos)) {
            return false;
        }
        Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        // Up to Minecraft 1.18 a name such as minecraft:village stood for what is a tag of several structures now.
        boolean tag = target.startsWith("#") || !structures.containsKey(id);
        TagKey<Structure> key = TagKey.create(Registries.STRUCTURE, id);
        return level.structureManager()
                .getStructureWithPieceAt(pos, holder -> tag ? holder.is(key) : holder.is(id)) != null;
    }

    private boolean isAt(WorldTask task, BlockPos pos) {
        List<Integer> from = numbers(task.data().get("position"));
        List<Integer> size = numbers(task.data().get("size"));
        if (from.size() < 3 || size.size() < 3
                || !RawData.bool(task.data(), "ignore_dimension", false) && !isIn(task.target())) {
            return false;
        }
        int[] at = {pos.getX(), pos.getY(), pos.getZ()};
        for (int axis = 0; axis < 3; axis++) {
            if (at[axis] < from.get(axis) || at[axis] >= (long) from.get(axis) + size.get(axis)) {
                return false;
            }
        }
        return true;
    }

    private static List<Integer> numbers(Object raw) {
        List<Integer> out = new ArrayList<>();
        if (raw instanceof List<?> list) {
            list.forEach(value -> {
                if (value instanceof Number number) {
                    out.add(number.intValue());
                }
            });
        }
        return out;
    }

    // ------------------------------------------------------------ observation

    private void checkObservations(QuestProgressEngine engine) {
        HitResult target = lookedAt();
        for (WorldTask task : observations) {
            if (!matches(task, target)) {
                observedTicks.remove(task.id());
            } else if (observedTicks.merge(task.id(), 1L, Long::sum) > RawData.integer(task.data(), "timer", 0)) {
                engine.raiseProgress(player.getUUID(), task, 1L);
            }
        }
    }

    private HitResult lookedAt() {
        HitResult block = player.pick(player.blockInteractionRange(), 1.0F, false);
        Vec3 eye = player.getEyePosition();
        double range = player.entityInteractionRange();
        if (block.getType() != HitResult.Type.MISS) {
            range = Math.min(range, eye.distanceTo(block.getLocation()));
        }
        Vec3 reach = player.getViewVector(1.0F).scale(range);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(player, eye, eye.add(reach),
                player.getBoundingBox().expandTowards(reach).inflate(1.0), e -> !e.isSpectator() && e.isPickable(),
                range * range);
        return entity != null ? entity : block;
    }

    private boolean matches(WorldTask task, HitResult hit) {
        String target = task.target();
        // Older files number the types, newer ones name them.
        String type = RawData.lower(task.data(), "observe_type", "0");
        if (hit instanceof EntityHitResult entityHit) {
            Entity entity = entityHit.getEntity();
            return switch (type) {
                case "5", "entity_type" -> is(entity.typeHolder(), Registries.ENTITY_TYPE, target);
                case "6", "entity_type_tag" -> is(entity.typeHolder(), Registries.ENTITY_TYPE, asTag(target));
                default -> false;
            };
        }
        if (!(hit instanceof BlockHitResult blockHit) || hit.getType() == HitResult.Type.MISS) {
            return false;
        }
        BlockState state = player.level().getBlockState(blockHit.getBlockPos());
        BlockEntity entity = player.level().getBlockEntity(blockHit.getBlockPos());
        return switch (type) {
            case "0", "block" -> is(state.typeHolder(), Registries.BLOCK, target);
            case "1", "block_tag" -> is(state.typeHolder(), Registries.BLOCK, asTag(target));
            case "2", "block_state" -> matchesState(state, entity, target);
            case "3", "block_entity" -> entity != null && matchesState(state, entity, target);
            case "4", "block_entity_type" -> entity != null && target.equals(
                    String.valueOf(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType())));
            default -> false;
        };
    }

    private static String asTag(String target) {
        return target.startsWith("#") ? target : "#" + target;
    }

    private boolean matchesState(BlockState state, BlockEntity entity, String target) {
        try {
            var wanted = BlockStateParser.parseForTesting(
                    player.level().holderLookup(Registries.BLOCK), target, true);
            return wanted.map(
                    exact -> state.is(exact.blockState().getBlock())
                            && exact.properties().entrySet().stream()
                            .allMatch(p -> state.getValue(p.getKey()).equals(p.getValue()))
                            && hasData(entity, exact.nbt()),
                    tag -> state.is(tag.tag()) && hasData(entity, tag.nbt()));
        } catch (CommandSyntaxException e) {
            return false;
        }
    }

    private boolean hasData(BlockEntity entity, net.minecraft.nbt.CompoundTag wanted) {
        return wanted == null || entity != null && net.minecraft.nbt.NbtUtils.compareNbt(
                wanted, entity.saveWithFullMetadata(player.registryAccess()), true);
    }
}
