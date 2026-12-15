package com.af9.core.compat.adastra.logistics;

import com.af9.core.AF9Core;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

/**
 * Cargo rockets on their way. A rocket that has left the atmosphere with a destination is taken out of its level and
 * kept here, as the data of the entity (its hold and its fuel included), until its flight time is over; then it is put
 * into the destination's level high above the launch pad and lands on it ({@link CargoRocket}'s descent). Kept in the
 * overworld's data storage, so a flight survives a restart of the server. Flights are checked once a second.
 */
public final class CargoFlights extends SavedData {

    private static final String NAME = "af9_cargo_flights";
    /** A launch pad's chunks are loaded for this long (ticks) before the rocket arrives, and kept loaded while it lands. */
    private static final int ARRIVAL_RADIUS = 2;
    /** How high above the pad the rocket appears: the descent is what the players see. */
    private static final int DESCENT_HEIGHT = 120;

    private record Flight(long arrival, GlobalPos target, CompoundTag rocket) {}

    private final List<Flight> flights = new ArrayList<>();
    /**
     * Landing pads that are spoken for, by the rocket (its UUID) that is to land on them or stands on them after landing.
     * One rocket per pad: a pad is free again when its rocket lifts off or is gone ({@link #release}).
     */
    private final java.util.Map<GlobalPos, java.util.UUID> reservations = new java.util.LinkedHashMap<>();

    public static CargoFlights get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(CargoFlights::load, CargoFlights::new, NAME);
    }

    /**
     * Takes the rocket out of its level and puts it on its way. Flight time: ten seconds, and twenty more for another
     * dimension.
     */
    public static void depart(CargoRocket rocket, GlobalPos target) {
        MinecraftServer server = rocket.getServer();
        if (server == null) return;
        boolean otherDimension = !rocket.level().dimension().equals(target.dimension());
        long arrival = server.overworld().getGameTime() + (otherDimension ? 30 : 10) * 20L;
        CompoundTag data = new CompoundTag();
        rocket.saveWithoutId(data);
        data.putString("id", String.valueOf(net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(rocket.getType())));
        CargoFlights flights = get(server);
        flights.flights.add(new Flight(arrival, target, data));
        flights.setDirty();
        rocket.departing = true;
        rocket.discard();
    }

    // ---- one rocket at a time per pad ----

    /** Whether a rocket other than {@code self} holds the pad, stands on it, or is coming to it. */
    public static boolean isBusy(MinecraftServer server, GlobalPos pad, java.util.UUID self) {
        CargoFlights flights = get(server);
        java.util.UUID holder = flights.reservations.get(pad);
        if (holder != null && !holder.equals(self)) {
            if (flights.alive(server, pad, holder)) return true;
            flights.reservations.remove(pad); // its rocket is gone: the pad is free
            flights.setDirty();
        }
        // a rocket standing there that nobody reserved for (placed by hand)
        ServerLevel level = server.getLevel(pad.dimension());
        if (level != null && level.isLoaded(pad.pos())) {
            return !level.getEntitiesOfClass(CargoRocket.class, LaunchPads.above(pad.pos()), other -> !other.getUUID().equals(self)).isEmpty();
        }
        return false;
    }

    /** Whether the rocket that holds a pad still exists: on its way, or in the pad's level. When it cannot be told, yes. */
    private boolean alive(MinecraftServer server, GlobalPos pad, java.util.UUID holder) {
        for (Flight flight : flights) {
            if (flight.rocket().hasUUID("UUID") && flight.rocket().getUUID("UUID").equals(holder)) return true;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(holder) != null) return true;
        }
        ServerLevel level = server.getLevel(pad.dimension());
        if (level == null || !level.isLoaded(pad.pos())) return true;
        // the pad's chunk is loaded and the rocket is nowhere: gone (a rocket still coming down is in its level)
        return false;
    }

    public static void reserve(MinecraftServer server, GlobalPos pad, java.util.UUID rocket) {
        CargoFlights flights = get(server);
        if (!rocket.equals(flights.reservations.put(pad, rocket))) flights.setDirty();
    }

    /** Frees every pad the rocket holds, except {@code keep} (null: all of them). */
    public static void release(MinecraftServer server, java.util.UUID rocket, @org.jetbrains.annotations.Nullable GlobalPos keep) {
        CargoFlights flights = get(server);
        if (flights.reservations.entrySet().removeIf(entry -> entry.getValue().equals(rocket) && !entry.getKey().equals(keep))) {
            flights.setDirty();
        }
    }

    /** How many rockets are on their way (for the loaders' screens and the logs). */
    public int count() {
        return flights.size();
    }

    // ---- arrival ----

    /** Forge's server tick: once a second look at the flights. */
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) return;
        CargoFlights flights = get(server);
        if (flights.flights.isEmpty()) return;
        long now = server.overworld().getGameTime();
        boolean changed = false;
        for (Iterator<Flight> it = flights.flights.iterator(); it.hasNext(); ) {
            Flight flight = it.next();
            if (flight.arrival() > now) continue;
            if (arrive(server, flight)) {
                it.remove();
                changed = true;
            }
        }
        if (changed) flights.setDirty();
    }

    /** @return false when the destination cannot be reached right now (its dimension is missing): the flight waits. */
    private static boolean arrive(MinecraftServer server, Flight flight) {
        ServerLevel level = server.getLevel(flight.target().dimension());
        if (level == null) {
            AF9Core.LOGGER.warn("A cargo rocket waits: the dimension {} is not there", flight.target().dimension().location());
            return false;
        }
        BlockPos pad = flight.target().pos();
        ChunkPos chunk = new ChunkPos(pad);
        level.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT, chunk, ARRIVAL_RADIUS, 0);
        // the pad's chunk now, so the pad can be looked at (the entity is placed above it)
        level.getChunk(chunk.x, chunk.z, ChunkStatus.FULL, true);
        Optional<Entity> created = EntityType.create(flight.rocket(), level);
        if (created.isEmpty() || !(created.get() instanceof CargoRocket rocket)) {
            AF9Core.LOGGER.error("A cargo rocket was lost on its way to {}: its data could not be read back", flight.target());
            if (flight.rocket().hasUUID("UUID")) release(server, flight.rocket().getUUID("UUID"), null);
            return true;
        }
        rocket.arriveAbove(level, pad, Math.min(level.getMaxBuildHeight() - 8, pad.getY() + DESCENT_HEIGHT));
        level.addFreshEntity(rocket);
        return true;
    }

    // ---- saving ----

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Flight flight : flights) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Arrival", flight.arrival());
            entry.putString("Dimension", flight.target().dimension().location().toString());
            entry.putLong("Pad", flight.target().pos().asLong());
            entry.put("Rocket", flight.rocket());
            list.add(entry);
        }
        tag.put("Flights", list);
        ListTag held = new ListTag();
        for (java.util.Map.Entry<GlobalPos, java.util.UUID> entry : reservations.entrySet()) {
            CompoundTag pad = new CompoundTag();
            pad.putString("Dimension", entry.getKey().dimension().location().toString());
            pad.putLong("Pad", entry.getKey().pos().asLong());
            pad.putUUID("Rocket", entry.getValue());
            held.add(pad);
        }
        tag.put("Reserved", held);
        return tag;
    }

    private static CargoFlights load(CompoundTag tag) {
        CargoFlights flights = new CargoFlights();
        for (Tag raw : tag.getList("Flights", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            ResourceLocation dimension = ResourceLocation.tryParse(entry.getString("Dimension"));
            if (dimension == null) continue;
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dimension);
            flights.flights.add(new Flight(entry.getLong("Arrival"), GlobalPos.of(key, BlockPos.of(entry.getLong("Pad"))),
                    entry.getCompound("Rocket")));
        }
        for (Tag raw : tag.getList("Reserved", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            ResourceLocation dimension = ResourceLocation.tryParse(entry.getString("Dimension"));
            if (dimension == null || !entry.hasUUID("Rocket")) continue;
            flights.reservations.put(GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(entry.getLong("Pad"))),
                    entry.getUUID("Rocket"));
        }
        return flights;
    }
}
