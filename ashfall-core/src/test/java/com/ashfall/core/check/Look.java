package com.ashfall.core.check;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.machine.OrbitalLithographyMachine;
import com.ashfall.core.registry.AshfallTabs;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Takes pictures of the mod in a client by itself (gradlew runLook -Plook=item,sky,machine ids): the items, the skies, the
 * machines at work and their screens. The pictures are in run/look/screenshots.
 */
@Mod(value = "ashfall_check", dist = Dist.CLIENT)
public final class Look {

    private record Shot(String name, int ticks, Runnable before) {}

    private final List<Shot> shots = new ArrayList<>();
    private Shot shot;
    private int age, tick;
    private Scenarios scenarios;
    private MetaMachine subject;
    private int place = 400;

    public Look(IEventBus modBus) {
        String what = System.getProperty("ashfall.look", "");
        if (!what.isEmpty()) NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> tick(what));
    }

    private void tick(String what) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
        if (++tick == 40) plan(what);
        if (tick < 60) return;
        if (scenarios != null) server(scenarios::tick);
        if (shot == null) {
            if (shots.isEmpty()) {
                mc.stop();
                return;
            }
            shot = shots.removeFirst();
            age = 0;
            shot.before.run();
        }
        if (++age < shot.ticks) return;
        Screenshot.grab(mc.gameDirectory, shot.name + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> {});
        ServerCheck.LOGGER.info("shot {}", shot.name);
        shot = null;
    }

    private void plan(String what) {
        server(() -> {
            player().setGameMode(GameType.CREATIVE);
            player().getInventory().clearContent();
        });
        Minecraft.getInstance().gui.hud.toggle();
        for (String one : what.split(",")) {
            switch (one) {
                case "item" -> items();
                case "sky" -> skies();
                case "mk2" -> mk2();
                default -> {
                    if (one.startsWith("jei:")) {
                        shots.add(new Shot("jei_" + one.substring(4), 20, () -> LookJei.show(one.substring(4))));
                        shots.add(new Shot("close", 2, () -> Minecraft.getInstance().gui.setScreen(null)));
                    } else machine(one);
                }
            }
        }
    }

    private void items() {
        int perPage = 26 * 13, all = AshfallTabs.contents().size();
        for (int page = 0; page * perPage < all; page++) {
            int from = page * perPage;
            shots.add(new Shot("items_" + page, 30, () -> Minecraft.getInstance().gui.setScreen(new Screen(Component.empty()) {

                @Override
                public void extractRenderState(GuiGraphicsExtractor graphics) {
                    graphics.fill(0, 0, width, height, 0xFF707070);
                    List<ItemStack> items = AshfallTabs.contents();
                    for (int i = from; i < Math.min(items.size(), from + perPage); i++) {
                        graphics.item(items.get(i), 4 + (i - from) % 26 * 18, 4 + (i - from) / 26 * 18);
                    }
                }
            })));
        }
        shots.add(new Shot("close", 2, () -> Minecraft.getInstance().gui.setScreen(null)));
    }

    private void skies() {
        for (String dimension : List.of("asteroid_field", "ceres", "zephyr", "zephyr_orbit", "kronos", "kronos_orbit", "helios", "helios_orbit")) {
            boolean orbit = dimension.endsWith("orbit");
            shots.add(new Shot("sky_" + dimension, 220, () -> server(() -> {
                ServerLevel level = level("ashfall:" + dimension);
                int y = orbit ? 120 : Math.max(level.getChunk(0, 0).getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, 8, 8) + 12, 90);
                camera(level, new Vec3(8, y, 8), orbit ? 30 : 45, orbit ? 55 : -12);
            })));
            shots.add(new Shot("up_" + dimension, 30, () -> server(() -> camera(level("ashfall:" + dimension), player().position(), 90, -70))));
        }
    }

    private void machine(String name) {
        var found = GTRegistries.MACHINES.getValue(Identifier.fromNamespaceAndPath("gtceu", name));
        if (found == null) {
            ServerCheck.LOGGER.error("no machine {}", name);
            return;
        }
        if (!(found instanceof MultiblockMachineDefinition definition)) {
            shots.add(new Shot(name, 60, () -> server(() -> {
                ServerLevel overworld = Minecraft.getInstance().getSingleplayerServer().overworld();
                BlockPos at = new BlockPos(60000 + place++ * 32, 120, 0);
                overworld.getChunk(at);
                overworld.setBlockAndUpdate(at, found.defaultBlockState());
                subject = MetaMachine.getMachine(overworld, at);
                face(overworld, Vec3.atCenterOf(at).add(1, 1, -2), Vec3.atCenterOf(at));
            })));
            shots.add(new Shot(name + "_screen", 60, () -> server(() -> open(subject))));
            shots.add(new Shot("close", 2, () -> Minecraft.getInstance().player.closeContainer()));
            return;
        }
        shots.add(new Shot(name, 260, () -> server(() -> {
            ServerLevel overworld = Minecraft.getInstance().getSingleplayerServer().overworld();
            Scenarios now = new Scenarios(overworld, List.of(definition), place++);
            now.hold = true;
            now.tick();
            scenarios = now;
            if (now.running == null) return;
            subject = now.running.machine;
            look(subject, 1F);
        })));
        shots.add(new Shot(name + "_screen", 40, () -> server(() -> {
            if (subject != null) open(subject);
        })));
        if (name.equals("space_elevator")) shots.add(new Shot("close", 10, () -> Minecraft.getInstance().player.closeContainer()));
        if (name.equals("space_elevator")) shots.add(new Shot("module_screen", 60, () -> server(() -> {
            BlockPos at = subject.getBlockPos();
            for (BlockPos pos : BlockPos.betweenClosed(at.offset(-20, -3, -20), at.offset(20, 8, 20))) {
                if (subject.getLevel().getBlockEntity(pos) instanceof com.ashfall.core.elevator.SpaceModuleMachine module) {
                    open(module);
                    return;
                }
            }
        })));
        shots.add(new Shot("close", 2, () -> {
            scenarios = null;
            subject = null;
            Minecraft.getInstance().player.closeContainer();
        }));
    }

    private void mk2() {
        BlockPos at = new BlockPos(3200, 250, 3200);
        ResourceKey<net.minecraft.world.level.Level> orbit = ResourceKey.create(Registries.DIMENSION, AshfallCore.id("kronos_orbit"));
        float[][] views = { { 75, 20, 75 }, { 20, 5, 20 }, { 9, -48, 9 }, { 60, -130, 30 }, { 12, 12, -12 } };
        for (int i = 0; i < views.length; i++) {
            int view = i;
            shots.add(new Shot("mk2_" + i, i == 0 ? 500 : 120, () -> server(() -> {
                ServerLevel level = level("ashfall:kronos_orbit");
                if (view == 0) {
                    var station = (OrbitalLithographyMachine) ServerCheck.build(level, (MultiblockMachineDefinition) GTRegistries.MACHINES
                            .getValue(Identifier.parse("gtceu:orbital_lithography_station")), Direction.UP, at, true);
                    ServerCheck.LOGGER.info("mk2 formed {}", station.isFormed());
                    NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) -> power(station));
                }
                Vec3 from = Vec3.atCenterOf(at).add(views[view][0], views[view][1], views[view][2]);
                face(level, from, Vec3.atCenterOf(at).add(0, Math.clamp(views[view][1], -110, 0) - (view == 0 ? 35 : 0), 0));
            })));
        }
    }

    /** The station's rings turn with its auxiliary power on. */
    private static void power(OrbitalLithographyMachine station) {
        try {
            for (var part : station.getParts()) {
                if (part instanceof com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine hatch)
                    hatch.energyContainer.setEnergyStored(hatch.energyContainer.getEnergyCapacity());
            }
        } catch (RuntimeException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Looks at the whole structure from its front, a little from the side and above. */
    private void look(MetaMachine machine, float far) {
        BlockPos at = machine.getBlockPos();
        int[] box = { at.getX(), at.getY(), at.getZ(), at.getX(), at.getY(), at.getZ() };
        com.ashfall.core.pattern.AshfallPatterns.forEach((com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine) machine, (pos, info) -> {
            box[0] = Math.min(box[0], pos.getX());
            box[1] = Math.min(box[1], pos.getY());
            box[2] = Math.min(box[2], pos.getZ());
            box[3] = Math.max(box[3], pos.getX());
            box[4] = Math.max(box[4], pos.getY());
            box[5] = Math.max(box[5], pos.getZ());
        });
        Vec3 centre = new Vec3((box[0] + box[3] + 1) / 2.0, (box[1] + box[4] + 1) / 2.0, (box[2] + box[5] + 1) / 2.0);
        double size = Math.max(Math.max(box[3] - box[0], box[5] - box[2]), box[4] - box[1]) + 2;
        Direction front = machine.getFrontFacing().getAxis().isVertical() ? Direction.EAST : machine.getFrontFacing();
        Vec3 from = centre.add(front.getStepX() * size * far, size * 0.35 * far, front.getStepZ() * size * far)
                .add(front.getClockWise().getStepX() * size * 0.45, 0, front.getClockWise().getStepZ() * size * 0.45);
        face((ServerLevel) machine.getLevel(), from, centre);
    }

    private void open(MetaMachine machine) {
        ServerPlayer player = player();
        BlockPos pos = machine.getBlockPos();
        Direction front = machine.getFrontFacing();
        camera((ServerLevel) machine.getLevel(), Vec3.atCenterOf(pos).add(front.getStepX() * 2, -1.5, front.getStepZ() * 2), front.getOpposite().toYRot(), 0);
        var result = player.gameMode.useItemOn(player, player.level(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), front, pos, false));
        ServerCheck.LOGGER.info("clicked {} at {} {}: {}", machine.getDefinition().getId(), pos, front, result);
    }

    private void face(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 way = to.subtract(from);
        camera(level, from, (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90,
                (float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG));
    }

    private void camera(ServerLevel level, Vec3 at, float yaw, float pitch) {
        ServerPlayer player = player();
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(level, at.x, at.y - player.getEyeHeight(), at.z, Set.of(), yaw, pitch, true);
    }

    private static ServerLevel level(String id) {
        return Minecraft.getInstance().getSingleplayerServer().getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(id)));
    }

    private static ServerPlayer player() {
        return Minecraft.getInstance().getSingleplayerServer().getPlayerList().getPlayers().getFirst();
    }

    private static void server(Runnable action) {
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try {
                action.run();
            } catch (RuntimeException | Error e) {
                ServerCheck.LOGGER.error("look", e);
            }
        });
    }
}
