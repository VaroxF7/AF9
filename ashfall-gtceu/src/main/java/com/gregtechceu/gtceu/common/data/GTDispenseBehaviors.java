package com.gregtechceu.gtceu.common.data;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.common.entity.DynamiteEntity;

import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import com.mojang.serialization.MapCodec;

import java.util.List;

/**
 * What dispensers do with our items. The types are registered here, the behaviors which items point to are data in
 * {@code data/gtceu/dispense_behavior}.
 */
public final class GTDispenseBehaviors {

    private static final DeferredRegister<MapCodec<? extends DispenseBehavior>> TYPES = DeferredRegister
            .create(Registries.DISPENSE_BEHAVIOR_TYPE, GTCEu.MOD_ID);

    public static final ResourceKey<List<DispenseBehavior>> DYNAMITE = ResourceKey
            .create(Registries.DISPENSE_BEHAVIOR, GTCEu.id("dynamite"));

    static {
        TYPES.register("throw_dynamite", () -> ThrowDynamite.MAP_CODEC);
    }

    private GTDispenseBehaviors() {}

    public static void init(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /** Throws a lit stick of dynamite. */
    public record ThrowDynamite() implements DispenseBehavior {

        public static final MapCodec<ThrowDynamite> MAP_CODEC = MapCodec.unit(new ThrowDynamite());

        @Override
        public DispenseResult execute(BlockSource source, ItemStack dispensed) {
            Vec3 position = source.center();
            Direction direction = source.state().getValue(DispenserBlock.FACING);
            DynamiteEntity dynamite = new DynamiteEntity(position.x(), position.y(), position.z(), source.level());
            dynamite.setItem(dispensed);
            dynamite.shoot(direction.getStepX(), direction.getStepY(), direction.getStepZ(), 1.1F, 6.0F);
            source.level().addFreshEntity(dynamite);
            dispensed.shrink(1);
            return DispenseResult.success(dispensed);
        }

        @Override
        public MapCodec<ThrowDynamite> codec() {
            return MAP_CODEC;
        }
    }
}
