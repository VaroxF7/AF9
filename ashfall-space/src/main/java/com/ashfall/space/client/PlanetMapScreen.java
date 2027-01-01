package com.ashfall.space.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import com.ashfall.space.AshfallSpace;
import com.ashfall.space.entity.RocketEntity;
import com.ashfall.space.net.FlyToPayload;
import com.ashfall.space.planet.Planet;

/** The map the pilot gets in orbit: the sun, the planets on their rounds, and the facts of the one picked. */
public class PlanetMapScreen extends Screen {
    private static final Identifier SUN = AshfallSpace.id("textures/planet/sun.png");
    private static final int PANEL = 132;
    private static final int TEXT = 0xFFE9E7DE;
    private static final int DIM = 0xFF8F9399;
    private static final int EMBER = 0xFFEE7A22;
    private static final int GOOD = 0xFF55B8B5;
    private static final int BAD = 0xFFCF5218;
    private static final int STARS = 220;

    private record Body(Identifier id, Planet planet) {}

    private final RocketEntity rocket;
    private final List<Body> bodies = new ArrayList<>();
    private @Nullable Body selected;
    private Button fly;

    public PlanetMapScreen(RocketEntity rocket) {
        super(Component.translatable("gui.ashfall_space.planet_map"));
        this.rocket = rocket;
    }

    @Override
    protected void init() {
        this.bodies.clear();
        this.rocket.level().registryAccess().lookupOrThrow(Planet.REGISTRY).listElements().forEach(holder -> this.bodies.add(new Body(holder.key().identifier(), holder.value())));
        this.bodies.sort(java.util.Comparator.comparing(body -> body.id().toString()));
        Identifier before = this.selected == null ? null : this.selected.id();
        this.selected = this.bodies.stream().filter(body -> body.id().equals(before)).findFirst().orElse(null);
        this.fly = this.addRenderableWidget(Button.builder(Component.translatable("gui.ashfall_space.fly"), button -> this.flyTo()).bounds(this.width - PANEL + 8, this.height - 30, PANEL - 16, 20).build());
        this.updateButton();
    }

    private void flyTo() {
        if (this.selected != null) {
            ClientPacketDistributor.sendToServer(new FlyToPayload(this.selected.id()));
            this.onClose();
        }
    }

    private boolean isHere(Body body) {
        return body.planet().dimension().equals(this.rocket.level().dimension());
    }

    private int cost(Body body) {
        return this.isHere(body) ? 0 : body.planet().travelFuel();
    }

    /** What the flight home from there takes, lift-off included, so that nobody strands without a warning. */
    private int wayBack(Body body) {
        return this.isHere(body) ? 0 : this.bodies.stream().filter(this::isHere).findFirst().map(here -> RocketEntity.LIFT_OFF_FUEL + here.planet().travelFuel()).orElse(0);
    }

    private void updateButton() {
        this.fly.setVisible(this.selected != null);
        this.fly.active = this.selected != null && this.selected.planet().tier() <= this.rocket.tier() && this.rocket.fuel() >= this.cost(this.selected);
        if (this.selected != null) {
            this.fly.setMessage(Component.translatable(this.isHere(this.selected) ? "gui.ashfall_space.land" : "gui.ashfall_space.fly"));
        }
    }

    @Override
    public void tick() {
        if (this.rocket.isRemoved() || this.rocket.phase() != RocketEntity.Phase.ORBIT) {
            this.onClose();
        } else {
            this.updateButton();
        }
    }

    // ---- where things are ----

    private float unit() {
        float outer = 1;
        for (Body body : this.bodies) {
            if (body.planet().parent().isEmpty()) {
                outer = Math.max(outer, body.planet().orbit().radius());
            }
        }
        return Math.min(1.6F, (Math.min(this.width - PANEL, (this.height - 20) * 1.55F) / 2F - 34) / outer);
    }

    private float[] position(Planet planet, int depth) {
        float[] middle = planet.parent().filter(p -> depth < 4).flatMap(id -> this.bodies.stream().filter(b -> b.id().equals(id)).findFirst()).map(b -> this.position(b.planet(), depth + 1))
                .orElseGet(() -> new float[] { (this.width - PANEL) / 2F, this.height / 2F + 4 });
        float angle = Util.getMillis() / 1000F / planet.orbit().period() * Mth.TWO_PI + planet.orbit().radius();
        float radius = planet.orbit().radius() * (planet.parent().isPresent() ? 1 : this.unit());
        return new float[] { middle[0] + Mth.cos(angle) * radius, middle[1] + Mth.sin(angle) * radius * 0.62F };
    }

    private @Nullable Body at(double x, double y) {
        Body best = null;
        for (Body body : this.bodies) {
            float[] p = this.position(body.planet(), 0);
            float reach = Math.max(8, body.planet().orbit().size() / 2F + 3);
            if (Mth.square(x - p[0]) + Mth.square(y - p[1]) < reach * reach && (best == null || body.planet().orbit().size() < best.planet().orbit().size())) {
                best = body;
            }
        }
        return best;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.x() < this.width - PANEL) {
            Body body = this.at(event.x(), event.y());
            if (body != null) {
                this.selected = body;
                this.updateButton();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    // ---- drawing ----

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        g.fill(0, 0, this.width, this.height, 0xFF08090E);
        RandomSource random = RandomSource.create(26L);
        for (int i = 0; i < STARS; i++) {
            int x = random.nextInt(Math.max(1, this.width));
            int y = random.nextInt(Math.max(1, this.height));
            float twinkle = 0.55F + 0.45F * Mth.sin(Util.getMillis() / 900F + i * 2.4F);
            int alpha = (int) ((i % 9 == 0 ? 230 : 120) * twinkle);
            int size = i % 23 == 0 ? 2 : 1;
            g.fill(x, y, x + size, y + size, alpha << 24 | (i % 7 == 0 ? 0xFFC768 : i % 5 == 0 ? 0x93DED1 : 0xE9E7DE));
        }
        for (Body body : this.bodies) {
            this.drawOrbit(g, body);
        }
        sprite(g, SUN, (this.width - PANEL) / 2F, this.height / 2F + 4, 64);
        Body hovered = this.at(g.mouseX(), g.mouseY());
        for (Body body : this.bodies) {
            float[] p = this.position(body.planet(), 0);
            int size = body.planet().orbit().size();
            sprite(g, Planet.texture(body.id()), p[0], p[1], size);
            if (body == this.selected || body == hovered) {
                this.brackets(g, Math.round(p[0]), Math.round(p[1]), size / 2 + 4, body == this.selected ? EMBER : DIM);
            }
            Component name = Planet.name(body.id());
            g.text(this.font, name, Math.round(p[0]) - this.font.width(name) / 2, Math.round(p[1]) + (this.isBehindParent(body, p[1]) ? -size / 2 - 14 : size / 2 + 6), body == this.selected ? TEXT : DIM, false);
        }
        g.fill(0, 0, this.width, 18, 0xE014161D);
        g.fill(0, 18, this.width, 19, EMBER);
        g.text(this.font, this.title, 8, 5, TEXT, false);
        this.drawPanel(g);
    }

    /** A moon on the far half of its round gets its name above it, so that it does not run into the planet. */
    private boolean isBehindParent(Body body, float y) {
        return body.planet().parent().flatMap(id -> this.bodies.stream().filter(b -> b.id().equals(id)).findFirst()).map(b -> y < this.position(b.planet(), 0)[1]).orElse(false);
    }

    private static void sprite(GuiGraphicsExtractor g, Identifier texture, float x, float y, int size) {
        g.pose().pushMatrix();
        g.pose().translate(x - size / 2F, y - size / 2F);
        g.blit(GuiPipeline.TEXTURED, texture, 0, 0, 0, 0, size, size, size, size);
        g.pose().popMatrix();
    }

    private void drawOrbit(GuiGraphicsExtractor g, Body body) {
        boolean moon = body.planet().parent().isPresent();
        float[] middle = moon ? this.bodies.stream().filter(b -> b.id().equals(body.planet().parent().get())).findFirst().map(b -> this.position(b.planet(), 0)).orElse(null)
                : new float[] { (this.width - PANEL) / 2F, this.height / 2F + 4 };
        if (middle == null) {
            return;
        }
        float radius = body.planet().orbit().radius() * (moon ? 1 : this.unit());
        int dots = Math.clamp((int) (radius * 1.6F), 24, 260);
        for (int i = 0; i < dots; i++) {
            float angle = i * Mth.TWO_PI / dots;
            int x = Math.round(middle[0] + Mth.cos(angle) * radius);
            int y = Math.round(middle[1] + Mth.sin(angle) * radius * 0.62F);
            g.fill(x, y, x + 1, y + 1, body == this.selected ? 0xA0EE7A22 : 0x50ADB0B1);
        }
    }

    private void brackets(GuiGraphicsExtractor g, int x, int y, int r, int color) {
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                int cx = x + sx * r;
                int cy = y + sy * r;
                g.fill(Math.min(cx, cx - sx * 5), cy, Math.max(cx, cx - sx * 5) + 1, cy + 1, color);
                g.fill(cx, Math.min(cy, cy - sy * 5), cx + 1, Math.max(cy, cy - sy * 5) + 1, color);
            }
        }
    }

    private void drawPanel(GuiGraphicsExtractor g) {
        int x = this.width - PANEL;
        g.fill(x, 19, this.width, this.height, 0xE014161D);
        g.fill(x, 19, x + 1, this.height, 0xFF3F4450);
        int tx = x + 9;
        if (this.selected == null) {
            g.text(this.font, Component.translatable("gui.ashfall_space.pick"), tx, 30, DIM, false);
        } else {
            Planet planet = this.selected.planet();
            sprite(g, Planet.texture(this.selected.id()), x + PANEL / 2F, 58, 48);
            g.centeredText(this.font, Planet.name(this.selected.id()), x + PANEL / 2, 90, TEXT);
            int y = 108;
            y = this.line(g, tx, y, "gravity", String.format("%.2f g", planet.gravity()), TEXT);
            y = this.line(g, tx, y, "air", Component.translatable(planet.oxygen() ? "gui.ashfall_space.breathable" : "gui.ashfall_space.vacuum").getString(), planet.oxygen() ? GOOD : BAD);
            y = this.line(g, tx, y, "tier", String.valueOf(planet.tier()), planet.tier() <= this.rocket.tier() ? GOOD : BAD);
            y = this.line(g, tx, y, "needs", this.cost(this.selected) + " mB", this.rocket.fuel() >= this.cost(this.selected) ? GOOD : BAD);
            int back = this.wayBack(this.selected);
            if (back > 0 && !planet.oxygen()) {
                this.line(g, tx, y, "back", back + " mB", this.rocket.fuel() - this.cost(this.selected) >= back ? GOOD : BAD);
            }
        }
        int barY = this.height - 52;
        g.text(this.font, Component.translatable("gui.ashfall_space.fuel", this.rocket.fuel(), RocketEntity.TANK), tx, barY - 11, DIM, false);
        g.fill(tx, barY, this.width - 9, barY + 6, 0xFF0E0F14);
        g.fill(tx + 1, barY + 1, tx + 1 + (PANEL - 20) * this.rocket.fuel() / RocketEntity.TANK, barY + 5, EMBER);
    }

    private int line(GuiGraphicsExtractor g, int x, int y, String key, String value, int color) {
        g.text(this.font, Component.translatable("gui.ashfall_space." + key), x, y, DIM, false);
        g.text(this.font, value, this.width - 9 - this.font.width(value), y, color, false);
        return y + 13;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
