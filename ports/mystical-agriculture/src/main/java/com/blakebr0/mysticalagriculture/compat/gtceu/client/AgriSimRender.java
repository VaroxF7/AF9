package com.blakebr0.mysticalagriculture.compat.gtceu.client;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.compat.gtceu.AgriSimMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.client.renderer.buffer.MultiBufferSource;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRender;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRenderManager;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRenderType;
import com.gregtechceu.gtceu.client.util.RenderUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

/**
 * The crops on the soil of a running Agriculture Simulation Bed. Each plant has its own growth cycle, and a new run
 * replaces the plants one by one. Nothing is placed in the world.
 */
public class AgriSimRender extends DynamicRender<IRecipeLogicMachine, AgriSimRender> {
    public static final MapCodec<AgriSimRender> CODEC = MapCodec.unit(AgriSimRender::new);
    public static final DynamicRenderType<IRecipeLogicMachine, AgriSimRender> TYPE = new DynamicRenderType<>(CODEC);

    /** A new run replaces the plants within this time. */
    private static final int REPLACE_TICKS = 200;
    /** A garden nobody looked at for this long starts over. */
    private static final int STALE_TICKS = 100;
    private static final int SCAN_TICKS = 20;
    private static final Random RANDOM = new Random();

    private final Map<AgriSimMachine, Garden> gardens = new WeakHashMap<>();

    public static void register() {
        DynamicRenderManager.register(MysticalAgriculture.resource("agri_sim"), TYPE);
    }

    @Override
    public DynamicRenderType<IRecipeLogicMachine, AgriSimRender> getType() {
        return TYPE;
    }

    @Override
    public boolean shouldRender(IRecipeLogicMachine machine, Vec3 camera) {
        return machine instanceof AgriSimMachine bed && bed.isFormed() && bed.isShowCrops() && !bed.getGrowingSeed().isEmpty()
                && centre(bed).closerThan(camera, getViewDistance());
    }

    @Override
    public AABB getRenderBoundingBox(IRecipeLogicMachine machine) {
        return machine instanceof AgriSimMachine bed
                ? AABB.ofSize(centre(bed), 14, 14, 14)
                : super.getRenderBoundingBox(machine);
    }

    private static Vec3 centre(AgriSimMachine bed) {
        var back = RelativeDirection.BACK.getRelativeFacing(bed.getFrontFacing(), bed.getUpwardsFacing(), bed.isFlipped());
        return Vec3.atCenterOf(bed.getBlockPos().relative(back, AgriSimMachine.GARDEN_BACK / 2));
    }

    @Override
    public void render(IRecipeLogicMachine machine, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight, int packedOverlay) {
        if (!(machine instanceof AgriSimMachine bed) || !bed.isFormed() || !bed.isShowCrops() || bed.getGrowingSeed().isEmpty()) return;
        var level = bed.getLevel();
        if (!(level instanceof BlockAndTintGetter tinted)) return;

        var now = level.getGameTime() + partialTick;
        var garden = gardens.computeIfAbsent(bed, _ -> new Garden());
        garden.update(bed, level, now);

        for (var entry : garden.plants.entrySet()) {
            var plant = entry.getValue();
            if (plant.crop == null) continue;

            var offset = entry.getKey().subtract(bed.getBlockPos());
            poseStack.pushPose();
            poseStack.translate(offset.getX(), offset.getY(), offset.getZ());
            RenderUtil.drawBlock(tinted, entry.getKey(), grown(plant.crop, plant.growth(now)), buffer, poseStack);
            poseStack.popPose();
        }
    }

    private static Block cropOf(String seed) {
        var id = Identifier.tryParse(seed);
        return id != null && BuiltInRegistries.ITEM.getValue(id) instanceof BlockItem item ? item.getBlock() : null;
    }

    /** The crop at the given growth (0 to 1), spread over the stages it has. */
    private static BlockState grown(Block crop, float growth) {
        var state = crop.defaultBlockState();
        for (var property : state.getProperties()) {
            if (property instanceof IntegerProperty age && age.getName().equals("age")) {
                var stages = age.getPossibleValues();
                return state.setValue(age, stages.get(Math.min(stages.size() - 1, (int) (growth * stages.size()))));
            }
        }
        return state;
    }

    private static final class Garden {
        private final Map<BlockPos, Plant> plants = new LinkedHashMap<>();
        private float scanned = Float.NEGATIVE_INFINITY;
        private float drawn = Float.NEGATIVE_INFINITY;
        private String seed = "";
        private Block crop;
        private int run = -1;

        void update(AgriSimMachine bed, Level level, float now) {
            if (now - drawn > STALE_TICKS) {
                plants.clear();
                scanned = Float.NEGATIVE_INFINITY;
            }
            drawn = now;

            if (run != bed.getRun() || !seed.equals(bed.getGrowingSeed())) {
                run = bed.getRun();
                seed = bed.getGrowingSeed();
                crop = cropOf(seed);
                for (var plant : plants.values()) plant.replace(crop, now);
            }

            if (now - scanned >= SCAN_TICKS) {
                scanned = now;
                for (var soil : bed.gardenSoil()) {
                    var pos = soil.above();
                    if (AgriSimMachine.soilLevel(level.getBlockState(soil)) < 0 || !level.getBlockState(pos).isAir()) {
                        plants.remove(pos);
                    } else if (!plants.containsKey(pos)) {
                        var plant = new Plant();
                        plant.replace(crop, now);
                        plants.put(pos, plant);
                    }
                }
            }

            for (var plant : plants.values()) plant.tick(now);
        }
    }

    private static final class Plant {
        /** 35 to 65 seconds. */
        private final float cycle = 700 + RANDOM.nextInt(600);
        private Block crop;
        private float born;
        private Block next;
        private float nextAt = Float.POSITIVE_INFINITY;

        void replace(Block crop, float now) {
            next = crop;
            nextAt = now + RANDOM.nextInt(REPLACE_TICKS);
        }

        void tick(float now) {
            if (now < nextAt) return;
            // the same crop again keeps growing
            if (next != crop) born = nextAt;
            crop = next;
            nextAt = Float.POSITIVE_INFINITY;
        }

        /** Grows, stands ripe for the last tenth of the cycle, starts over. */
        float growth(float now) {
            return Math.min(1F, (now - born) % cycle / (cycle * 0.9F));
        }
    }
}
