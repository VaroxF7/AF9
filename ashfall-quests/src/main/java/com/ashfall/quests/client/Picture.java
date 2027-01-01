package com.ashfall.quests.client;

import com.ashfall.quests.AshfallQuests;
import com.ashfall.quests.model.QuestIcon;
import com.ashfall.quests.neoforge.GameItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Something square that can be drawn at any size: an item, a fluid or a texture.
 */
sealed interface Picture {

    Pattern FTB_SHAPE = Pattern.compile("ftbquests:textures/shapes/(\\w+)/(outline|shape|background)\\.png");

    void draw(GuiGraphicsExtractor gui, double x, double y, double width, double height, int color);

    default void draw(GuiGraphicsExtractor gui, double x, double y, double size) {
        draw(gui, x, y, size, size, 0xFFFFFFFF);
    }

    /** Returns false for a texture of the pack or of a mod that is not there. */
    default boolean exists() {
        return true;
    }

    /** The item to look up recipes for, or an empty stack. */
    default ItemStack item() {
        return ItemStack.EMPTY;
    }

    static Picture of(Item item) {
        return new OfItem(new ItemStack(item));
    }

    /** One of the textures of this mod. */
    static Picture own(String name) {
        return new OfTexture(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "textures/gui/" + name + ".png"));
    }

    /** Returns null if there is no icon, or if its texture does not exist. */
    @Nullable
    static Picture of(@Nullable QuestIcon icon) {
        return switch (icon) {
            case null -> null;
            case QuestIcon.ItemIcon item -> {
                ItemStack stack = GameItems.stack(item.itemId(), item.components(), 1, registries());
                yield new OfItem(stack.isEmpty() ? GameItems.missing(item.itemId()) : stack);
            }
            case QuestIcon.TextureIcon texture -> {
                Picture found = texture(texture.textureId());
                yield found.exists() ? found : null;
            }
        };
    }

    static HolderLookup.Provider registries() {
        return Minecraft.getInstance().level.registryAccess();
    }

    /** Names with an ending are files, names without one are sprites of an atlas, such as {@code gtceu:item/motor}. */
    static Picture texture(String name) {
        if (name.startsWith("item:")) {
            String id = name.substring("item:".length());
            ItemStack stack = GameItems.stack(id, Map.of(), 1, registries());
            return new OfItem(stack.isEmpty() ? GameItems.missing(id) : stack);
        }
        Identifier id = Identifier.tryParse(name);
        if (id == null) {
            return new OfTexture(Identifier.withDefaultNamespace("textures/missing.png"));
        }
        // Books use the shapes of quests as pictures; those are in this mod.
        Matcher shape = FTB_SHAPE.matcher(name);
        if (shape.matches()) {
            return own("shape/" + shape.group(1) + (shape.group(2).equals("outline") ? "_edge" : "_fill"));
        }
        return name.endsWith(".png") ? new OfTexture(id) : new OfSprite(id);
    }

    record OfItem(ItemStack stack) implements Picture {
        @Override
        public void draw(GuiGraphicsExtractor gui, double x, double y, double width, double height, int color) {
            if (GameItems.isMissing(stack)) {
                own("missing").draw(gui, x, y, width, height, color);
                return;
            }
            gui.pose().pushMatrix();
            gui.pose().translate((float) x, (float) y);
            gui.pose().scale((float) (width / 16.0), (float) (height / 16.0));
            gui.fakeItem(stack, 0, 0);
            gui.pose().popMatrix();
        }

        @Override
        public ItemStack item() {
            return stack;
        }
    }

    record OfTexture(Identifier texture) implements Picture {
        private static final Map<Identifier, Boolean> EXISTS = new HashMap<>();

        @Override
        public boolean exists() {
            return EXISTS.computeIfAbsent(texture,
                    id -> Minecraft.getInstance().getResourceManager().getResource(id).isPresent());
        }

        @Override
        public void draw(GuiGraphicsExtractor gui, double x, double y, double width, double height, int color) {
            gui.pose().pushMatrix();
            gui.pose().translate((float) x, (float) y);
            gui.pose().scale((float) width, (float) height);
            gui.blit(GuiPipeline.TEXTURED, texture, 0, 0, 0.0F, 0.0F, 1, 1, 1, 1, color);
            gui.pose().popMatrix();
        }
    }

    record OfSprite(Identifier sprite) implements Picture {
        private static final Map<Identifier, Optional<TextureAtlasSprite>> FOUND = new HashMap<>();

        /** To be called when textures may have been loaded again. */
        static void forget() {
            FOUND.clear();
            OfTexture.EXISTS.clear();
        }

        private Picture file() {
            return new OfTexture(sprite.withPath(path -> "textures/" + path + ".png"));
        }

        @Override
        public boolean exists() {
            return FOUND.computeIfAbsent(sprite, OfSprite::find).isPresent() || file().exists();
        }

        @Override
        public void draw(GuiGraphicsExtractor gui, double x, double y, double width, double height, int color) {
            TextureAtlasSprite found = FOUND.computeIfAbsent(sprite, OfSprite::find).orElse(null);
            if (found == null) {
                file().draw(gui, x, y, width, height, color);
                return;
            }
            drawSprite(gui, found, x, y, width, height, color);
        }

        private static Optional<TextureAtlasSprite> find(Identifier id) {
            for (Identifier atlasId : new Identifier[]{AtlasIds.ITEMS, AtlasIds.BLOCKS, AtlasIds.GUI}) {
                var atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(atlasId);
                TextureAtlasSprite sprite = atlas.getSprite(id);
                if (sprite != atlas.missingSprite()) {
                    return Optional.of(sprite);
                }
            }
            return Optional.empty();
        }
    }

    record OfFluid(Fluid fluid) implements Picture {
        static Picture byId(String id) {
            Identifier parsed = Identifier.tryParse(id);
            return parsed == null || !BuiltInRegistries.FLUID.containsKey(parsed)
                    || BuiltInRegistries.FLUID.getValue(parsed) == Fluids.EMPTY
                    ? new OfItem(GameItems.missing(id)) : new OfFluid(BuiltInRegistries.FLUID.getValue(parsed));
        }

        @Override
        public void draw(GuiGraphicsExtractor gui, double x, double y, double width, double height, int color) {
            var state = fluid.defaultFluidState();
            var model = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(state);
            int tint = model.fluidTintSource() == null ? 0xFFFFFFFF : 0xFF000000 | model.fluidTintSource().color(state);
            drawSprite(gui, model.stillMaterial().sprite(), x, y, width, height, tint);
        }

        @Override
        public ItemStack item() {
            return new ItemStack(BuiltInRegistries.ITEM.getValueOrThrow(fluid.getBucket()));
        }
    }

    private static void drawSprite(GuiGraphicsExtractor gui, TextureAtlasSprite sprite,
                                   double x, double y, double width, double height, int color) {
        gui.pose().pushMatrix();
        gui.pose().translate((float) x, (float) y);
        gui.pose().scale((float) (width / 16.0), (float) (height / 16.0));
        gui.blitSprite(GuiPipeline.TEXTURED, sprite, 0, 0, 16, 16, color);
        gui.pose().popMatrix();
    }
}
