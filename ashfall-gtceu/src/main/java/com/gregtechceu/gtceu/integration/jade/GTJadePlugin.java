package com.gregtechceu.gtceu.integration.jade;

import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.Accessor;
import snownee.jade.api.view.ViewGroup;
import snownee.jade.api.view.IServerExtensionProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderSet;
import snownee.jade.api.harvest.ToolTypeRegistry;
import snownee.jade.api.harvest.ToolType;
import snownee.jade.api.harvest.ToolTier;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import com.gregtechceu.gtceu.common.data.GTMaterialItems;
import com.gregtechceu.gtceu.integration.jade.provider.*;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

import com.tterrag.registrate.util.entry.ItemProviderEntry;
import snownee.jade.api.*;

import java.util.List;
import java.util.Objects;

@WailaPlugin
public class GTJadePlugin implements IWailaPlugin {

    @Override
    public void register(IWailaCommonRegistration registration) {
        register(registration, new ElectricContainerBlockProvider(),
                new WorkableBlockProvider(),
                new ControllableBlockProvider(),
                new RecipeLogicProvider(),
                new ParallelProvider(),
                new RecipeOutputProvider(),
                new MultiblockStructureProvider(),
                new MaintenanceBlockProvider(),
                new ExhaustVentBlockProvider(),
                new SteamBoilerBlockProvider(),
                new AutoOutputBlockProvider(),
                new CableBlockProvider(),
                new MachineModeProvider(),
                new StainedColorProvider(),
                new HazardCleanerBlockProvider(),
                new TransformerBlockProvider(),
                new DiodeModeProvider(),
                new PrimitivePumpBlockProvider(),
                new DataBankBlockProvider(),
                new EnergyConverterModeProvider(),
                new BatteryStorageInfoProvider(),
                new LDPEndpointProvider(),
                new ProgrammableCircuitProvider());

        if (GTCEu.Mods.isAE2Loaded()) {
            register(registration, new MEGridConnectedProvider(), new MEPatternBufferProvider(),
                    new MEPatternBufferProxyProvider());
        }

        registration.registerItemStorage(new ServerStorage<>(GTItemStorageProvider.INSTANCE), MetaMachine.class);
        registration.registerFluidStorage(new ServerStorage<>(GTFluidStorageProvider.INSTANCE), MetaMachine.class);
        registration.registerFluidStorage(new ServerStorage<>(FluidPipeStorageProvider.INSTANCE), FluidPipeBlockEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        register(registration,
                new ElectricContainerBlockProvider(),
                new WorkableBlockProvider(),
                new ControllableBlockProvider(),
                new RecipeLogicProvider(),
                new ParallelProvider(),
                new RecipeOutputProvider(),
                new MultiblockStructureProvider(),
                new MaintenanceBlockProvider(),
                new ExhaustVentBlockProvider(),
                new SteamBoilerBlockProvider(),
                new AutoOutputBlockProvider(),
                new MachineModeProvider(),
                new StainedColorProvider(),
                new HazardCleanerBlockProvider(),
                new TransformerBlockProvider(),
                new DiodeModeProvider(),
                new PrimitivePumpBlockProvider(),
                new DataBankBlockProvider(),
                new LDPEndpointProvider(),
                new EnergyConverterModeProvider(),
                new BatteryStorageInfoProvider(),
                new CableBlockProvider(),
                new ProgrammableCircuitProvider());

        if (GTCEu.Mods.isAE2Loaded()) {
            register(registration, new MEGridConnectedProvider(), new MEPatternBufferProvider(),
                    new MEPatternBufferProxyProvider());
        }

        registration.registerItemStorageClient(GTItemStorageProvider.INSTANCE);
        registration.registerFluidStorageClient(GTFluidStorageProvider.INSTANCE);
        registration.registerFluidStorageClient(FluidPipeStorageProvider.INSTANCE);
        registration.addHarvestPlugin(GTJadePlugin::registerHarvestTools);
    }

    /** Jade refuses data providers that are also tooltip providers, so only the server half of ours is handed over. */
    private record ServerData(IServerDataProvider<BlockAccessor> provider) implements IServerDataProvider<BlockAccessor> {

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            provider.appendServerData(data, accessor);
        }

        @Override
        public boolean shouldRequestData(BlockAccessor accessor) {
            return provider.shouldRequestData(accessor);
        }

        @Override
        public Identifier getUid() {
            return provider.getUid();
        }

        @Override
        public int getDefaultPriority() {
            return provider.getDefaultPriority();
        }
    }

    private record ServerStorage<T>(IServerExtensionProvider<T> provider) implements IServerExtensionProvider<T> {

        @Override
        public List<ViewGroup<T>> getGroups(Accessor<?> accessor) {
            return provider.getGroups(accessor);
        }

        @Override
        public boolean shouldRequestData(Accessor<?> accessor) {
            return provider.shouldRequestData(accessor);
        }

        @Override
        public Identifier getUid() {
            return provider.getUid();
        }

        @Override
        public int getDefaultPriority() {
            return provider.getDefaultPriority();
        }
    }

    @SafeVarargs
    public static void register(IWailaCommonRegistration reg, IServerDataProvider<BlockAccessor>... providers) {
        for (var provider : providers) {
            Class<? extends BlockEntity> clazz = BlockEntity.class;

            if (provider instanceof MachineInfoProvider<?, ?> machineInfoProvider)
                clazz = machineInfoProvider.machineType;
            if (provider instanceof MachineTraitProvider<?, ?>) clazz = MetaMachine.class;

            reg.registerBlockDataProvider(new ServerData(provider), clazz);
        }
    }

    public static void register(IWailaClientRegistration reg, IBlockComponentProvider... providers) {
        for (var provider : providers) {
            Class<? extends Block> clazz = Block.class;
            if (provider instanceof MachineInfoProvider<?, ?> || provider instanceof MachineTraitProvider<?, ?>) {
                clazz = MetaMachineBlock.class;
            }
            reg.registerBlockComponent(provider, clazz);
        }
    }

    private static void registerHarvestTools(ToolTypeRegistry registry) {
        GTMaterialItems.TOOL_ITEMS.columnMap().forEach((type, map) -> {
            boolean hasCustomHarvestTag = type.harvestTags.stream()
                    .anyMatch(tag -> !tag.location().getNamespace().equals(Identifier.DEFAULT_NAMESPACE));
            if ((type.toolDefinition.getTool(tag -> HolderSet.empty()).rules().isEmpty() && !hasCustomHarvestTag) || map.isEmpty()) return;

            List<Item> tools = map
                    .values()
                    .stream()
                    .filter(Objects::nonNull)
                    .filter(ItemProviderEntry::isBound)
                    .map(ItemProviderEntry::asItem)
                    .toList();
            if (tools.isEmpty()) return;
            ToolType toolType = registry.type(GTCEu.id(type.name));
            for (Item tool : tools) {
                toolType.addTier(ToolTier.item(tool));
            }
        });
    }
}
