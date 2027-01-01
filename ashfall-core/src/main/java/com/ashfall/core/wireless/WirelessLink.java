package com.ashfall.core.wireless;

import com.ashfall.core.common.StackData;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/**
 * A transmitter's link as a data stick carries it (item tag "ashfall_wireless"): the channel, and where the transmitter
 * is (for the tooltip and the messages).
 */
public record WirelessLink(UUID channel, Identifier dimension, BlockPos pos, int amperage) {

    public static final String TAG = "ashfall_wireless";

    public void write(ItemStack stick) {
        CompoundTag tag = new CompoundTag();
        tag.store("channel", UUIDUtil.CODEC, channel);
        tag.putString("dimension", dimension.toString());
        tag.putLong("pos", pos.asLong());
        tag.putInt("amperage", amperage);
        StackData.put(stick, TAG, tag);
    }

    /** The link on a data stick, or null. */
    public static WirelessLink read(ItemStack stick) {
        CompoundTag tag = StackData.get(stick, TAG);
        UUID channel = tag == null ? null : tag.read("channel", UUIDUtil.CODEC).orElse(null);
        if (channel == null) return null;
        Identifier dimension = Identifier.tryParse(tag.getStringOr("dimension", ""));
        return new WirelessLink(channel,
                dimension == null ? Identifier.fromNamespaceAndPath("minecraft", "overworld") : dimension,
                BlockPos.of(tag.getLongOr("pos", 0L)), tag.getIntOr("amperage", 0));
    }

    /** "x y z in dimension". */
    public Component where() {
        return Component.translatable("ashfall.wireless.where", pos.getX(), pos.getY(), pos.getZ(), dimension.toString());
    }

    /** First 8 characters of the channel id, as shown in the hatches' screens. */
    public static String shortId(UUID channel) {
        return channel == null ? "-" : channel.toString().substring(0, 8);
    }
}
