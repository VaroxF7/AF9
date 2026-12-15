package com.af9.core.compat.adastra.logistics;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Client to server: what the Cargo Loader's screen asks for. SELECT picks the destination pad, LAUNCH is the button, RENAME
 * names the pad the loader touches. The server checks that the player has that loader's screen open and is within reach.
 */
public record CargoLoaderPacket(BlockPos pos, Action action, @Nullable GlobalPos target, String name, int number) {

    public enum Action { SELECT, LAUNCH, RENAME, MODE, VALUE }

    public static CargoLoaderPacket select(BlockPos pos, GlobalPos target) {
        return new CargoLoaderPacket(pos, Action.SELECT, target, "", 0);
    }

    public static CargoLoaderPacket launch(BlockPos pos) {
        return new CargoLoaderPacket(pos, Action.LAUNCH, null, "", 0);
    }

    public static CargoLoaderPacket rename(BlockPos pos, String name) {
        return new CargoLoaderPacket(pos, Action.RENAME, null, name, 0);
    }

    public static CargoLoaderPacket mode(BlockPos pos, int mode) {
        return new CargoLoaderPacket(pos, Action.MODE, null, "", mode);
    }

    public static CargoLoaderPacket value(BlockPos pos, int value) {
        return new CargoLoaderPacket(pos, Action.VALUE, null, "", value);
    }

    public static void encode(CargoLoaderPacket packet, FriendlyByteBuf buffer) {
        buffer.writeBlockPos(packet.pos);
        buffer.writeEnum(packet.action);
        if (packet.action == Action.SELECT && packet.target != null) {
            buffer.writeResourceLocation(packet.target.dimension().location());
            buffer.writeBlockPos(packet.target.pos());
        } else if (packet.action == Action.RENAME) {
            buffer.writeUtf(packet.name, 64);
        } else if (packet.action == Action.MODE || packet.action == Action.VALUE) {
            buffer.writeVarInt(packet.number);
        }
    }

    public static CargoLoaderPacket decode(FriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        Action action = buffer.readEnum(Action.class);
        GlobalPos target = null;
        String name = "";
        int number = 0;
        if (action == Action.SELECT) {
            ResourceLocation dimension = buffer.readResourceLocation();
            target = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), buffer.readBlockPos());
        } else if (action == Action.RENAME) {
            name = buffer.readUtf(64);
        } else if (action == Action.MODE || action == Action.VALUE) {
            number = buffer.readVarInt();
        }
        return new CargoLoaderPacket(pos, action, target, name, number);
    }

    public static void handle(CargoLoaderPacket packet, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context ctx = context.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) return;
            if (!(player.containerMenu instanceof CargoLoaderMenu menu) || !menu.pos().equals(packet.pos)) return;
            if (!LaunchPads.near(player, packet.pos)) return;
            if (!(player.level().getBlockEntity(packet.pos) instanceof CargoLoaderBlockEntity loader)) return;
            switch (packet.action) {
                case SELECT -> {
                    if (packet.target != null) loader.selectTarget(packet.target);
                }
                case LAUNCH -> loader.tryLaunch();
                case RENAME -> loader.renamePad(packet.name);
                case MODE -> loader.setMode(packet.number);
                case VALUE -> loader.setValue(packet.number);
            }
        });
        ctx.setPacketHandled(true);
    }
}
