package com.ashfall.space.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.client.gui.HudLayer;

import com.ashfall.space.AshfallSpace;
import com.ashfall.space.entity.RocketEntity;
import com.ashfall.space.item.SpaceSuit;
import com.ashfall.space.planet.SpaceEnvironment;

/** Air gauge of the suit, and the instruments of the rocket. */
public final class SpaceHud implements HudLayer {
    public static final Identifier ID = AshfallSpace.id("instruments");
    private static final Identifier CANISTER = AshfallSpace.id("textures/item/oxygen_canister.png");
    private static final int TEXT = 0xFFE9E7DE;
    private static final int PANEL = 0xC014161D;
    private static final int EMBER = 0xFFEE7A22;
    private static final int AIR = 0xFF55B8B5;
    private static final int ALARM = 0xFFE0481C;

    @Override
    public void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.gui.hud.isHidden() || player.isSpectator() || mc.gui.screen() instanceof PlanetMapScreen) {
            return;
        }
        if (player.getVehicle() instanceof RocketEntity rocket) {
            this.rocket(g, mc.font, player, rocket);
        } else if (SpaceSuit.isWorn(player) || SpaceEnvironment.needsSuit(player) && !player.isCreative()) {
            this.air(g, mc.font, player);
        }
    }

    private void air(GuiGraphicsExtractor g, Font font, Player player) {
        int air = SpaceSuit.isWorn(player) ? SpaceSuit.air(player) : 0;
        boolean low = air < SpaceSuit.CAPACITY / 10;
        boolean blink = low && player.tickCount / 10 % 2 == 0;
        int x = 8;
        int y = 8;
        g.fill(x, y, x + 92, y + 22, PANEL);
        g.fill(x, y, x + 2, y + 22, low ? ALARM : AIR);
        g.blit(GuiPipeline.TEXTURED, CANISTER, x + 4, y + 3, 0, 0, 16, 16, 16, 16);
        g.text(font, String.format("%d:%02d", air / 1200, air / 20 % 60), x + 23, y + 4, blink ? ALARM : TEXT, false);
        g.fill(x + 23, y + 14, x + 87, y + 18, 0xFF0E0F14);
        g.fill(x + 23, y + 14, x + 23 + 64 * air / SpaceSuit.CAPACITY, y + 18, low ? ALARM : AIR);
    }

    private void rocket(GuiGraphicsExtractor g, Font font, Player player, RocketEntity rocket) {
        int middle = g.guiWidth() / 2;
        int fuelWidth = 80;
        int x = 8;
        int y = g.guiHeight() / 2 - 62;
        double ground = player.level().getHeight(Heightmap.Types.MOTION_BLOCKING, rocket.getBlockX(), rocket.getBlockZ());
        double top = rocket.orbitHeight();
        int height = 110;
        // altitude ladder
        g.fill(x, y, x + 60, y + height + 14, PANEL);
        g.fill(x, y, x + 2, y + height + 14, EMBER);
        for (int i = 0; i <= 10; i++) {
            int ty = y + 7 + i * (height - 10) / 10;
            g.fill(x + 7, ty, x + (i % 5 == 0 ? 15 : 11), ty + 1, 0xFF8F9399);
        }
        float part = (float) Math.clamp((rocket.getY() - ground) / Math.max(1, top - ground), 0, 1);
        int my = y + 7 + Math.round((1 - part) * (height - 10));
        g.fill(x + 6, my - 1, x + 19, my + 2, EMBER);
        g.text(font, Math.max(0, Math.round(rocket.getY() - ground)) + " m", x + 22, my - 3, TEXT, false);
        g.text(font, String.format("%+.0f m/s", rocket.getDeltaMovement().y * 20), x + 7, y + height + 3, 0xFFADB0B1, false);
        // fuel
        int fy = g.guiHeight() / 2 + 72;
        g.fill(x, fy, x + fuelWidth + 12, fy + 21, PANEL);
        g.fill(x, fy, x + 2, fy + 21, EMBER);
        g.text(font, Component.translatable("gui.ashfall_space.fuel_short", rocket.fuel()), x + 7, fy + 4, TEXT, false);
        g.fill(x + 7, fy + 14, x + 7 + fuelWidth, fy + 18, 0xFF0E0F14);
        g.fill(x + 7, fy + 14, x + 7 + fuelWidth * rocket.fuel() / RocketEntity.TANK, fy + 18, EMBER);
        // what to do now
        Component hint = switch (rocket.phase()) {
            case IDLE -> Component.translatable("hud.ashfall_space.hold_jump", Minecraft.getInstance().options.keyJump.getTranslatedKeyMessage());
            case ORBIT -> Component.translatable("hud.ashfall_space.open_map", Minecraft.getInstance().options.keyJump.getTranslatedKeyMessage());
            case DESCENT -> Component.translatable("hud.ashfall_space.landing", Minecraft.getInstance().options.keyJump.getTranslatedKeyMessage());
            default -> null;
        };
        if (hint != null) {
            int hw = font.width(hint);
            g.fill(middle - hw / 2 - 5, 12, middle + hw / 2 + 5, 27, PANEL);
            g.text(font, hint, middle - hw / 2, 16, TEXT, false);
        }
        if (rocket.phase() == RocketEntity.Phase.COUNTDOWN) {
            int left = Math.max(0, Mth.ceil((RocketEntity.COUNTDOWN - rocket.timer()) / 20F));
            g.pose().pushMatrix();
            g.pose().translate(middle, g.guiHeight() / 4F);
            g.pose().scale(4, 4);
            String text = String.valueOf(left);
            g.text(font, text, -font.width(text) / 2, -4, left <= 3 ? EMBER : TEXT, true);
            g.pose().popMatrix();
        }
    }
}
