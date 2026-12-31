package com.gregtechceu.gtceu.client;

import net.neoforged.neoforge.event.AddAttributeTooltipsEvent;
import com.gregtechceu.gtceu.client.renderer.buffer.SubmitBufferSource;
import com.gregtechceu.gtceu.client.renderer.ToolOutlineRenderer;
import net.minecraft.core.ClientAsset;
import net.minecraft.client.gui.Hud;
import com.gregtechceu.gtceu.api.recipe.GTRecipeAccess;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesReceivedEvent;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.cosmetics.CapeRegistry;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.client.renderer.AABBHighlightRenderer;
import com.gregtechceu.gtceu.client.renderer.BlockHighlightRenderer;
import com.gregtechceu.gtceu.client.renderer.PatternPreviewRenderer;
import com.gregtechceu.gtceu.client.util.TooltipHelper;
import com.gregtechceu.gtceu.common.commands.GTClientCommands;
import com.gregtechceu.gtceu.common.data.GTAttributeModifierIds;
import com.gregtechceu.gtceu.common.data.GTMobEffects;
import com.gregtechceu.gtceu.common.module.MovementSpeedItemModule;
import com.gregtechceu.gtceu.common.module.SpeedItemModule;
import com.gregtechceu.gtceu.integration.map.ClientCacheManager;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.client.event.PlayerHeartTypeEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import com.mojang.blaze3d.vertex.PoseStack;


@EventBusSubscriber(modid = GTCEu.MOD_ID, value = Dist.CLIENT)
@OnlyIn(Dist.CLIENT)
public class ClientEventListener {

    @SubscribeEvent
    public static void onSubmitCustomGeometry(SubmitCustomGeometryEvent event) {
        var camera = event.getLevelRenderState().cameraRenderState;
        PoseStack poseStack = event.getPoseStack();
        float partialTick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);

        PatternPreviewRenderer.INSTANCE.draw(poseStack, event.getSubmitNodeCollector(), camera, partialTick);

        poseStack.pushPose();
        poseStack.translate(-camera.pos.x(), -camera.pos.y(), -camera.pos.z());
        try (var bufferSource = new SubmitBufferSource(event.getSubmitNodeCollector())) {
            AABBHighlightRenderer.INSTANCE.render(poseStack, bufferSource);
        }
        poseStack.popPose();
    }

    @SubscribeEvent
    public static void onExtractLevel(ExtractLevelRenderStateEvent event) {
        ToolOutlineRenderer.extractBreakingBlocks(event);
    }

    @SubscribeEvent
    public static void onPlayerRender(RenderPlayerEvent.Pre<?> event) {
        var renderState = event.getRenderState();
        var level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(renderState.id) instanceof Player player)) return;

        Identifier cape = CapeRegistry.getPlayerCapeTexture(player.getUUID());
        if (cape == null) return;
        PlayerSkin skin = renderState.skin;
        renderState.skin = new PlayerSkin(skin.body(), new ClientAsset.ResourceTexture(cape, cape), skin.elytra(),
                skin.model(), skin.secure());
    }

    @SubscribeEvent
    public static void updateFOV(ComputeFovModifierEvent event) {
        Player player = event.getPlayer();

        AttributeInstance speedAttribute = player.getAttribute(Attributes.MOVEMENT_SPEED);
        float walkingSpeed = player.getAbilities().getWalkingSpeed();
        if (speedAttribute == null || walkingSpeed <= 0) return;

        double cameraSpeed = getFovMovementSpeed(speedAttribute);
        if (cameraSpeed == speedAttribute.getValue()) return;

        // Replace movement speed but retain sprinting, potions, flight and other FOV changes.
        float originalFactor = ((float) speedAttribute.getValue() / walkingSpeed + 1) / 2;
        float correctedFactor = ((float) cameraSpeed / walkingSpeed + 1) / 2;
        if (!Float.isFinite(originalFactor) || originalFactor <= 0) return;
        double correction = event.getFovModifier() * (correctedFactor / originalFactor - 1) *
                Minecraft.getInstance().options.fovEffectScale().get();
        event.setNewFovModifier(event.getNewFovModifier() + (float) correction);
    }

    private static double getFovMovementSpeed(AttributeInstance attribute) {
        var modifiers = attribute.getModifiers().stream().filter(modifier -> {
            if (modifier.id().equals(GTAttributeModifierIds.BLOCK_SPEED_BOOST)) return false;
            var module = GTRegistries.ITEM_MODULES.getValue(modifier.id());
            return !(module instanceof SpeedItemModule || module instanceof MovementSpeedItemModule);
        }).toList();
        double base = attribute.getBaseValue();
        for (AttributeModifier mod : modifiers) {
            if (mod.operation() == AttributeModifier.Operation.ADD_VALUE) base += mod.amount();
        }

        double applied = base;
        for (AttributeModifier mod : modifiers) {
            if (mod.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) applied += base * mod.amount();
        }

        for (AttributeModifier mod : modifiers) {
            if (mod.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) applied *= 1 + mod.amount();
        }

        return attribute.getAttribute().value().sanitizeValue(applied);
    }

    @SubscribeEvent
    public static void onExtractBlockOutline(ExtractBlockOutlineRenderStateEvent event) {
        ToolOutlineRenderer.extractOutlines(event);
        if (event.isInTranslucentPass()) return;

        BlockHitResult target = event.getHitResult();
        event.addCustomRenderer((outline, collector, poseStack, levelRenderState) -> {
            try (var bufferSource = new SubmitBufferSource(collector)) {
                BlockHighlightRenderer.renderBlockHighlight(poseStack, levelRenderState.cameraRenderState.pos, target,
                        bufferSource);
            }
            return false;
        });
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTooltipEvent(ItemTooltipEvent event) {
        TooltipsHandler.appendTooltips(event.getItemStack(), event.getFlags(), event.getToolTip(), event.getContext());
    }

    @SubscribeEvent
    public static void onAttributeTooltipEvent(AddAttributeTooltipsEvent event) {
        TooltipsHandler.appendAttributeTooltips(event.getStack(), event::addTooltipLines, event.getContext());
    }

    @SubscribeEvent
    public static void onRenderPlayerHearts(PlayerHeartTypeEvent event) {
        if (event.getEntity().hasEffect(GTMobEffects.WEAK_POISON)) {
            event.setType(Hud.HeartType.POISONED);
        }
    }

    @SubscribeEvent
    public static void onClientTickEvent(ClientTickEvent.Post event) {
        TooltipHelper.onClientTick();
        EnvironmentalHazardClientHandler.INSTANCE.onClientTick();
        PatternPreviewRenderer.INSTANCE.clientTick();
        GTValues.CLIENT_TIME++;
    }

    @SubscribeEvent
    public static void onClientDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientCacheManager.allowReinit();
    }

    @SubscribeEvent
    public static void registerClientCommand(RegisterClientCommandsEvent event) {
        GTClientCommands.register(event.getDispatcher(), event.getBuildContext());
    }

    @SubscribeEvent
    public static void serverStopped(ServerStoppedEvent event) {
        ClientCacheManager.clearCaches();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void recipesSynced(RecipesReceivedEvent event) {
        GTRecipeAccess.setClientRecipes(event.getRecipeMap(), Minecraft.getInstance().hasSingleplayerServer());
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        GTRecipeAccess.clearClientRecipes();
    }
}
