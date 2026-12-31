package com.ashfall.terrain.client.sea;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import com.ashfall.terrain.TerraMod;
import com.ashfall.terrain.entity.SeaAnimal;

/**
 * One model class for all animals of the sea. The boxes come from {@code assets/ashfall_terrain/sea_models/<name>.json}, written together with the texture by
 * {@code tools/gen_sea_animals.py}; what moves is told by the names of the bones: fish beat their tail sideways, whales up and down, rays their wings, a jellyfish
 * its bell, and crabs and walruses their legs.
 */
public class SeaAnimalModel<T extends Mob> extends HierarchicalModel<T> {

    /** A bone with its place at rest. */
    private record Bone(ModelPart part, float phase, float side) {}

    private final ModelPart root, all;
    private final Map<String, ModelPart> bones = new HashMap<>();
    private final List<Bone> tentacles = new ArrayList<>(), arms = new ArrayList<>(), legs = new ArrayList<>(), shins = new ArrayList<>();
    private final boolean whale;

    public SeaAnimalModel(ModelPart root, String name, boolean seeThrough) {
        super(seeThrough ? RenderType::entityTranslucent : RenderType::entityCutoutNoCull);
        this.root = root;
        this.all = root.getChild("all");
        this.whale = name.endsWith("whale") || name.equals("beluga") || name.equals("narwhal");
        for (String bone : NAMES.get(name)) this.bones.put(bone, getAnyDescendantWithName(bone).orElseThrow());
        this.bones.forEach((bone, part) -> {
            float side = bone.contains("_right") ? -1.0F : 1.0F;
            char last = bone.charAt(bone.length() - 1);
            int number = Character.isDigit(last) ? last - '0' : bone.endsWith("_low") && Character.isDigit(bone.charAt(bone.length() - 5)) ? bone.charAt(bone.length() - 5) - '0' : 0;
            if (bone.startsWith("tentacle")) this.tentacles.add(new Bone(part, number * 1.7F, side));
            else if (bone.startsWith("arm")) this.arms.add(new Bone(part, number * 2.1F, side));
            else if (bone.startsWith("leg")) (bone.endsWith("_low") ? this.shins : this.legs).add(new Bone(part, number * 1.9F + (side > 0.0F ? 0.0F : 1.6F), side));
        });
    }

    /** The bones of every model, known since its file was read. */
    private static final Map<String, List<String>> NAMES = new ConcurrentHashMap<>();

    /** @param middle how far the middle of the animal is over its feet, in pixels of the model */
    public static LayerDefinition read(String name, float middle) {
        JsonObject file;
        try (InputStream in = TerraMod.class.getResourceAsStream("/assets/ashfall_terrain/sea_models/" + name + ".json")) {
            if (in == null) throw new IOException("missing sea model " + name);
            file = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("Terra: cannot read the sea model " + name, e);
        }
        MeshDefinition mesh = new MeshDefinition();
        Map<String, PartDefinition> parts = new HashMap<>();
        List<String> names = new ArrayList<>();
        PartDefinition all = mesh.getRoot().addOrReplaceChild("all", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F - middle, 0.0F));
        for (JsonElement e : file.getAsJsonArray("bones")) {
            JsonObject bone = e.getAsJsonObject();
            CubeListBuilder cubes = CubeListBuilder.create();
            for (JsonElement c : bone.getAsJsonArray("cubes")) {
                JsonObject cube = c.getAsJsonObject();
                float[] at = three(cube.getAsJsonArray("at")), size = three(cube.getAsJsonArray("size"));
                JsonArray uv = cube.getAsJsonArray("uv");
                cubes.texOffs(uv.get(0).getAsInt(), uv.get(1).getAsInt()).addBox(at[0], at[1], at[2], size[0], size[1], size[2],
                        new CubeDeformation(cube.has("grow") ? cube.get("grow").getAsFloat() : 0.0F));
            }
            float[] pivot = three(bone.getAsJsonArray("pivot")), turn = bone.has("rotation") ? three(bone.getAsJsonArray("rotation")) : new float[3];
            String id = bone.get("name").getAsString();
            PartDefinition parent = bone.has("parent") ? parts.get(bone.get("parent").getAsString()) : all;
            parts.put(id, parent.addOrReplaceChild(id, cubes, PartPose.offsetAndRotation(pivot[0], pivot[1], pivot[2],
                    turn[0] * Mth.DEG_TO_RAD, turn[1] * Mth.DEG_TO_RAD, turn[2] * Mth.DEG_TO_RAD)));
            names.add(id);
        }
        NAMES.put(name, names);
        JsonArray texture = file.getAsJsonArray("texture");
        return LayerDefinition.create(mesh, texture.get(0).getAsInt(), texture.get(1).getAsInt());
    }

    private static float[] three(JsonArray a) {
        return new float[] {a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }

    @Override
    public ModelPart root() {
        return this.root;
    }

    @Override
    public void setupAnim(T mob, float walk, float walkAmount, float age, float headYaw, float headPitch) {
        this.root.getAllParts().forEach(ModelPart::resetPose);
        if (mob instanceof SeaAnimal animal) {
            float part = age - mob.tickCount, beat = Mth.lerp(part, animal.beatBefore, animal.beat) * Mth.TWO_PI, bend = Mth.lerp(part, animal.bendBefore, animal.bend);
            switch (animal.traits().way()) {
                case SWIM -> swim(beat, bend, 0.35F + 0.65F * Math.min(1.6F, animal.effort), headPitch);
                case GLIDE -> glide(beat, bend, 0.4F + 0.6F * Math.min(1.5F, animal.effort), headPitch);
                case DRIFT -> pulse(age + mob.getId() * 7, 44 + mob.getId() % 17);
                case CRAWL -> crawl(walk, Math.min(1.0F, walkAmount * 3.0F), age);
            }
        } else if (this.bones.containsKey("rear")) {
            waddle(mob, walk, walkAmount, age, headYaw, headPitch);
        } else { // the small fish of the shoals
            float speed = mob.isInWater() ? 1.0F : 1.7F;
            turn("tail", 0.0F, -0.45F * speed * Mth.sin(0.65F * speed * age + mob.getId()), 0.0F);
            turn("fin_right", 0.0F, 0.0F, 0.25F * Mth.sin(0.4F * age));
            turn("fin_left", 0.0F, 0.0F, -0.25F * Mth.sin(0.4F * age));
            if (!mob.isInWater()) this.all.zRot = Mth.HALF_PI;
        }
    }

    private void turn(String bone, float x, float y, float z) {
        ModelPart part = this.bones.get(bone);
        if (part == null) return;
        part.xRot += x;
        part.yRot += y;
        part.zRot += z;
    }

    private void swim(float beat, float bend, float effort, float pitch) {
        this.all.xRot = pitch * Mth.DEG_TO_RAD;
        float wave = Mth.sin(beat), later = Mth.sin(beat - 0.9F), last = Mth.sin(beat - 1.8F);
        if (this.whale) { // up and down, from the loins
            this.all.y += wave * 0.8F * effort;
            this.all.xRot -= wave * 0.035F * effort;
            turn("tail", later * 0.16F * effort, bend * 0.25F, 0.0F);
            turn("tail2", later * 0.20F * effort, bend * 0.25F, 0.0F);
            turn("fluke", last * 0.42F * effort, bend * 0.1F, 0.0F);
            turn("head", -wave * 0.05F * effort, -bend * 0.18F, 0.0F);
            turn("fin_right", 0.0F, 0.12F * later, 0.14F * last - 0.2F * bend);
            turn("fin_left", 0.0F, -0.12F * later, -0.14F * last - 0.2F * bend);
            this.all.zRot = bend * 0.22F;
        } else if (this.bones.containsKey("clavus")) { // the sunfish sculls with its two long fins
            turn("fin_top", 0.0F, wave * 0.35F, wave * 0.30F);
            turn("fin_bottom", 0.0F, wave * 0.35F, -wave * 0.30F);
            turn("clavus", 0.0F, later * 0.16F - bend * 0.3F, 0.0F);
            turn("fin_right", 0.0F, 0.2F * last, 0.0F);
            turn("fin_left", 0.0F, -0.2F * last, 0.0F);
        } else {
            this.all.yRot += wave * 0.05F * effort;
            turn("head", 0.0F, wave * 0.08F * effort - bend * 0.2F, 0.0F);
            turn("tail", 0.0F, -later * 0.22F * effort + bend * 0.3F, 0.0F);
            turn("tail2", 0.0F, -later * 0.28F * effort + bend * 0.3F, 0.0F);
            turn("fluke", 0.0F, -last * 0.40F * effort, 0.0F);
            this.all.zRot = bend * 0.28F;
        }
    }

    private void glide(float beat, float bend, float effort, float pitch) {
        this.all.xRot = pitch * Mth.DEG_TO_RAD;
        this.all.zRot = bend * 0.45F;
        this.all.y -= Mth.sin(beat - 0.6F) * 1.1F * effort;
        float inner = Mth.sin(beat) * 0.34F * effort, outer = Mth.sin(beat - 0.9F) * 0.50F * effort;
        turn("wing_right", 0.0F, 0.0F, inner);
        turn("wing_left", 0.0F, 0.0F, -inner);
        turn("tip_right", 0.0F, 0.0F, outer);
        turn("tip_left", 0.0F, 0.0F, -outer);
        turn("tail", Mth.sin(beat - 1.6F) * 0.10F, bend * 0.35F, 0.0F);
    }

    /** The bell closes quickly and opens slowly, in step with the push the animal gets on the server. */
    private void pulse(float time, int length) {
        float t = Mth.positiveModulo(time, length) / length, squeeze = t < 0.18F ? Mth.sin(t / 0.18F * Mth.HALF_PI) : 1.0F - Mth.sin((t - 0.18F) / 0.82F * Mth.HALF_PI);
        ModelPart bell = this.bones.get("bell");
        bell.xScale = bell.zScale = 1.0F - 0.20F * squeeze;
        bell.yScale = 1.0F + 0.22F * squeeze;
        for (Bone b : this.tentacles) {
            float sway = 0.10F * Mth.sin(time * 0.045F + b.phase) + 0.16F * (1.0F - squeeze);
            if (Math.abs(b.part.x) > Math.abs(b.part.z)) b.part.zRot += b.part.x > 0.0F ? -sway : sway;
            else b.part.xRot += b.part.z > 0.0F ? sway : -sway;
        }
        for (Bone b : this.arms) b.part.xRot += 0.09F * Mth.sin(time * 0.05F + b.phase);
    }

    private void crawl(float walk, float amount, float age) {
        for (Bone b : this.legs) {
            float step = walk * 2.4F + b.phase;
            b.part.yRot += Mth.cos(step) * 0.22F * amount;
            b.part.zRot += b.side * (Math.max(0.0F, Mth.sin(step)) * 0.30F * amount + 0.015F * Mth.sin(age * 0.05F + b.phase));
        }
        for (Bone b : this.shins) b.part.zRot -= b.side * Math.max(0.0F, Mth.sin(walk * 2.4F + b.phase)) * 0.25F * amount;
        turn("claw_right", 0.0F, 0.06F * Mth.sin(age * 0.07F), 0.05F * Mth.sin(age * 0.05F));
        turn("claw_left", 0.0F, -0.06F * Mth.sin(age * 0.06F), -0.05F * Mth.sin(age * 0.055F));
    }

    private void waddle(T mob, float walk, float amount, float age, float yaw, float pitch) {
        boolean swims = mob.isInWater();
        turn("head", Mth.clamp(pitch, -30.0F, 30.0F) * Mth.DEG_TO_RAD, Mth.clamp(yaw, -40.0F, 40.0F) * Mth.DEG_TO_RAD, 0.0F);
        if (swims) {
            float beat = Mth.sin(age * 0.22F);
            turn("rear", 0.0F, beat * 0.22F, 0.0F);
            turn("foot_right", 0.2F, beat * 0.35F, 0.0F);
            turn("foot_left", 0.2F, beat * 0.35F, 0.0F);
            turn("fin_right", 0.5F, 0.0F, 0.5F + 0.3F * Mth.sin(age * 0.12F));
            turn("fin_left", 0.5F, 0.0F, -0.5F - 0.3F * Mth.sin(age * 0.12F));
            return;
        }
        float step = walk * 1.1F, hop = Math.min(1.0F, amount * 2.5F);
        this.all.y -= Math.abs(Mth.sin(step)) * 1.4F * hop;
        turn("body", Mth.sin(step) * 0.07F * hop, 0.0F, 0.0F);
        turn("rear", -Mth.sin(step) * 0.12F * hop, 0.0F, 0.0F);
        turn("fin_right", 0.0F, Mth.cos(step) * 0.45F * hop, 0.0F);
        turn("fin_left", 0.0F, Mth.cos(step) * 0.45F * hop, 0.0F);
        ModelPart body = this.bones.get("body");
        body.yScale = 1.0F + 0.012F * Mth.sin(age * 0.06F); // breathing
    }
}
