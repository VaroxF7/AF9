package com.ashfall.seasons.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import com.ashfall.seasons.api.ISeasonApi;
import com.ashfall.seasons.api.SeasonState;
import com.ashfall.seasons.api.SubSeason;

/**
 * Lightweight server-to-client synchronization payload carrying the current {@link SeasonState}.
 */
public record SeasonSyncPayload(
        int subSeasonOrdinal,
        int dayOfSubSeason,
        int daysPerSubSeason,
        float yearProgress,
        long totalDays
) implements CustomPacketPayload {

    public static final Type<SeasonSyncPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ISeasonApi.MOD_ID, "season_sync"));

    public static final StreamCodec<ByteBuf, SeasonSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SeasonSyncPayload::subSeasonOrdinal,
            ByteBufCodecs.VAR_INT, SeasonSyncPayload::dayOfSubSeason,
            ByteBufCodecs.VAR_INT, SeasonSyncPayload::daysPerSubSeason,
            ByteBufCodecs.FLOAT, SeasonSyncPayload::yearProgress,
            ByteBufCodecs.VAR_LONG, SeasonSyncPayload::totalDays,
            SeasonSyncPayload::new
    );

    public static SeasonSyncPayload fromState(SeasonState state) {
        return new SeasonSyncPayload(
                state.subSeason().ordinal(),
                state.dayOfSubSeason(),
                state.daysPerSubSeason(),
                state.yearProgress(),
                state.totalDays());
    }

    public SeasonState toState() {
        SubSeason sub = SubSeason.byIndex(subSeasonOrdinal);
        return new SeasonState(
                sub.season(),
                sub,
                Math.max(1, dayOfSubSeason),
                Math.max(1, daysPerSubSeason),
                yearProgress,
                totalDays);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
