package com.ashfall.core.wafer;

import com.gregtechceu.gtceu.common.machine.trait.CleanroomProviderTrait;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.minecraft.world.entity.EquipmentSlot;
import com.ashfall.core.AshfallConfig;
import com.ashfall.core.AshfallCore;
import com.ashfall.core.compat.curios.CuriosCompat;
import com.ashfall.core.litho.LithoMode;

import com.gregtechceu.gtceu.common.machine.multiblock.electric.CleanroomMachine;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Wafers and chips belong in a clean room: when a player takes a wafer (blank, printed or derived) or a chip into
 * their inventory, holds it on the cursor or puts it in the inventory crafting grid, it turns into its contaminated
 * version: the contaminated wafer of its substrate (ashfall:contaminated_&lt;substrate&gt;_wafer), or the contaminated
 * chip (ashfall:contaminated_&lt;chip&gt;, e.g. ashfall:contaminated_ram_chip).
 * <p>
 * Protected are players who wear gloves (an item of {@code #ashfall:wafer_gloves}, GT's Rubber Gloves or Hazmat
 * chestpiece, in an armor slot or a Curios slot) or who stand inside a formed, clean GT Cleanroom. Spectators are
 * exempt, creative players only if {@link AshfallConfig#CONTAMINATE_IN_CREATIVE} is off. Machines, pipes, chests and ME
 * systems never contaminate anything.
 * <p>
 * The wafers of a substrate are the item tag {@code #ashfall:wafers/<substrate>}, all of them {@code #ashfall:wafers}; the
 * chips are {@code #ashfall:chips} (kubejs/server_scripts/mods/gtceu/photolithography.js).
 */
@EventBusSubscriber(modid = AshfallCore.MOD_ID)
public final class WaferContamination {

    public static final TagKey<Item> ALL_WAFERS = ItemTags.create(Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "wafers"));
    public static final TagKey<Item> ALL_CHIPS = ItemTags.create(Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "chips"));
    public static final TagKey<Item> GLOVES = ItemTags.create(Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "wafer_gloves"));
    /** Ticks between two checks of a player's inventory. */
    public static final int CHECK_INTERVAL = 10;

    /** Substrate id -> its wafer tag, in {@link LithoMode} order. */
    private static final Map<String, TagKey<Item>> SUBSTRATE_TAGS = new LinkedHashMap<>();
    private static final Map<String, Item> CONTAMINATED = new LinkedHashMap<>();
    private static final Map<Item, Item> CONTAMINATED_CHIPS = new LinkedHashMap<>();

    static {
        for (LithoMode mode : LithoMode.values()) {
            SUBSTRATE_TAGS.put(mode.substrate,
                    ItemTags.create(Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "wafers/" + mode.substrate)));
        }
    }

    private WaferContamination() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.tickCount % CHECK_INTERVAL != 0 || player.isSpectator()) return;
        if (player.isCreative() && !AshfallConfig.CONTAMINATE_IN_CREATIVE.get()) return;

        Inventory inventory = player.getInventory();
        Container craft = player.inventoryMenu.getCraftSlots();
        ItemStack carried = player.containerMenu.getCarried();
        if (!hasSensitive(inventory) && !hasSensitive(craft) && !isSensitive(carried)) return;
        if (wearsGloves(player) || inCleanroom(player)) return;

        boolean changed = contaminateAll(inventory);
        changed |= contaminateAll(craft);
        ItemStack dirtyCarried = contaminate(carried);
        if (dirtyCarried != null) {
            player.containerMenu.setCarried(dirtyCarried);
            changed = true;
        }
        if (changed) {
            inventory.setChanged();
            player.containerMenu.broadcastChanges();
            player.sendOverlayMessage(Component.translatable("ashfall.wafer.contaminated").withStyle(ChatFormatting.RED));
        }
    }

    /** A wafer or a chip: something that contaminates in a player's hands. */
    public static boolean isSensitive(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(ALL_WAFERS) || stack.is(ALL_CHIPS));
    }

    private static boolean hasSensitive(Container container) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (isSensitive(container.getItem(i))) return true;
        }
        return false;
    }

    private static boolean contaminateAll(Container container) {
        boolean changed = false;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack dirty = contaminate(container.getItem(i));
            if (dirty != null) {
                container.setItem(i, dirty);
                changed = true;
            }
        }
        return changed;
    }

    /**
     * The contaminated wafer / chip for a wafer or chip stack (same count), or null if the stack does not contaminate.
     */
    public static ItemStack contaminate(ItemStack stack) {
        if (stack.isEmpty()) return null;
        if (stack.is(ALL_CHIPS)) {
            Item dirty = contaminatedChip(stack.getItem());
            return dirty == null ? null : new ItemStack(dirty, stack.getCount());
        }
        if (!stack.is(ALL_WAFERS)) return null;
        for (Map.Entry<String, TagKey<Item>> entry : SUBSTRATE_TAGS.entrySet()) {
            if (!stack.is(entry.getValue())) continue;
            Item dirty = contaminatedWafer(entry.getKey());
            return dirty == null ? null : new ItemStack(dirty, stack.getCount());
        }
        return null;
    }

    private static Item contaminatedWafer(String substrate) {
        return CONTAMINATED.computeIfAbsent(substrate, key -> {
            Item item = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID,
                    "contaminated_" + key + "_wafer"));
            if (item == null || item == Items.AIR) {
                AshfallCore.LOGGER.warn("Item ashfall:contaminated_{}_wafer not found", key);
                return null;
            }
            return item;
        });
    }

    /** ashfall:contaminated_&lt;chip's registry path&gt;. */
    private static Item contaminatedChip(Item chip) {
        return CONTAMINATED_CHIPS.computeIfAbsent(chip, key -> {
            Identifier id = BuiltInRegistries.ITEM.getKey(key);
            Item item = id == null ? null : BuiltInRegistries.ITEM.getValue(
                    Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "contaminated_" + id.getPath()));
            if (item == null || item == Items.AIR) {
                AshfallCore.LOGGER.warn("No contaminated item ashfall:contaminated_{}", id == null ? "?" : id.getPath());
                return null;
            }
            return item;
        });
    }

    /** In an armor slot or a Curios slot (GT puts its Rubber Gloves in the hands slot). */
    public static boolean wearsGloves(ServerPlayer player) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.isArmor() && player.getItemBySlot(slot).is(GLOVES)) return true;
        }
        return CuriosCompat.isEquipped(player, GLOVES);
    }

    /** Inside the walls of a formed, clean GT Cleanroom whose controller is at most one chunk away. */
    public static boolean inCleanroom(ServerPlayer player) {
        ServerLevel level = player.level();
        BlockPos pos = player.blockPosition();
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX + dx, chunkZ + dz);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (blockEntity instanceof CleanroomMachine cleanroom &&
                            cleanroom.isFormed() && isClean(cleanroom) && isInside(cleanroom, pos)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isClean(CleanroomMachine cleanroom) {
        for (var trait : cleanroom.getAllTraits()) {
            if (trait instanceof CleanroomProviderTrait provider && provider.isActive()) return true;
        }
        return false;
    }

    /** Strictly inside the bounding box of the cleanroom's walls, floor and ceiling. */
    private static boolean isInside(CleanroomMachine cleanroom, BlockPos pos) {
        var walls = cleanroom.getDefaultPatternState().getCache().keySet();
        if (walls.isEmpty()) return false;
        int px = pos.getX(), py = pos.getY(), pz = pos.getZ();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long at : walls) {
            BlockPos wall = BlockPos.of(at);
            minX = Math.min(minX, wall.getX());
            minY = Math.min(minY, wall.getY());
            minZ = Math.min(minZ, wall.getZ());
            maxX = Math.max(maxX, wall.getX());
            maxY = Math.max(maxY, wall.getY());
            maxZ = Math.max(maxZ, wall.getZ());
        }
        return px > minX && px < maxX && py > minY && py < maxY &&
                pz > minZ && pz < maxZ;
    }
}
