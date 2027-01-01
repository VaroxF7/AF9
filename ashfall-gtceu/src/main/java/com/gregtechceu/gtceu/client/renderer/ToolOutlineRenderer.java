package com.gregtechceu.gtceu.client.renderer;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.MaterialBlock;
import com.gregtechceu.gtceu.api.block.MaterialPipeBlock;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.stack.MaterialEntry;
import com.gregtechceu.gtceu.api.item.datacomponents.AoESymmetrical;
import com.gregtechceu.gtceu.api.item.tool.ToolHelper;
import com.gregtechceu.gtceu.api.machine.feature.ITieredMachine;
import com.gregtechceu.gtceu.api.machine.steam.SteamMachine;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.utils.GTUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.BlockBreakingRenderState;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.util.ARGB;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;

import com.mojang.blaze3d.vertex.PoseStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SortedSet;

/**
 * Draws the outlines of all blocks an area of effect tool is going to break, breaking animations for them, and the
 * colored outlines of materials, machines and wires.
 */
public final class ToolOutlineRenderer {

    private static final int NO_COLOR = 0;

    private ToolOutlineRenderer() {}

    public static void extractBreakingBlocks(ExtractLevelRenderStateEvent event) {
        ClientLevel level = event.getLevel();
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.isShiftKeyDown() ||
                !(Minecraft.getInstance().hitResult instanceof BlockHitResult hitResult)) {
            return;
        }
        BlockPos hitPos = hitResult.getBlockPos();
        SortedSet<BlockDestructionProgress> progresses = level.destructionProgress().get(hitPos.asLong());
        if (progresses == null || progresses.isEmpty()) return;

        int progress = progresses.last().getProgress();
        for (BlockPos pos : getAoEBlocks(level, player, hitResult)) {
            if (pos.equals(hitPos)) continue;
            event.getRenderState().blockBreakingRenderStates.add(new BlockBreakingRenderState(pos,
                    level.getBlockState(pos), progress, level.getModelData(pos)));
        }
    }

    public static void extractOutlines(ExtractBlockOutlineRenderStateEvent event) {
        ClientLevel level = event.getLevel();
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;

        List<BlockPos> positions = new ArrayList<>();
        if (!player.isShiftKeyDown()) {
            positions.addAll(getAoEBlocks(level, player, event.getHitResult()));
        }
        if (!positions.contains(event.getBlockPos())) positions.add(event.getBlockPos());
        // the colored outlines have to be drawn over the others
        positions.sort(Comparator.comparing(pos -> level.getBlockState(pos).getBlock() instanceof MaterialBlock));

        List<Outline> outlines = new ArrayList<>();
        for (BlockPos pos : positions) {
            BlockState state = level.getBlockState(pos);
            outlines.add(new Outline(pos, state.getShape(level, pos, event.getCollisionContext()),
                    getOutlineColor(level, pos, state)));
        }
        // leave it to the game if there's nothing special about the outline
        if (outlines.size() == 1 && outlines.getFirst().color == NO_COLOR) return;

        event.addCustomRenderer((state, collector, poseStack, levelState) -> {
            render(outlines, state, collector, poseStack, levelState);
            return true;
        });
    }

    private static List<BlockPos> getAoEBlocks(ClientLevel level, LocalPlayer player, BlockHitResult hitResult) {
        ItemStack stack = player.getMainHandItem();
        if (!ToolHelper.hasBehaviorsComponent(stack)) return List.of();
        AoESymmetrical aoe = ToolHelper.getAoEDefinition(stack);
        if (aoe.isZero() || !stack.isCorrectToolForDrops(level.getBlockState(hitResult.getBlockPos()))) {
            return List.of();
        }
        return ToolHelper.getHarvestableBlocks(aoe, new UseOnContext(player, InteractionHand.MAIN_HAND, hitResult));
    }

    private static int getOutlineColor(ClientLevel level, BlockPos pos, BlockState state) {
        var config = ConfigHolder.INSTANCE.client.renderer;
        var blockEntity = level.getBlockEntity(pos);

        MaterialEntry materialEntry = ChemicalHelper.getMaterialEntry(state.getBlock());
        if (config.coloredMaterialBlockOutline && materialEntry != null) {
            return ARGB.opaque(materialEntry.material().getMaterialRGB());
        }
        if (config.coloredTieredMachineOutline) {
            if (blockEntity instanceof SteamMachine steam) {
                return ARGB.opaque(steam.isHighPressure() ? GTValues.VC_HP_STEAM : GTValues.VC_LP_STEAM);
            }
            if (blockEntity instanceof ITieredMachine tiered) {
                return ARGB.opaque(GTValues.VCM[tiered.getTier()]);
            }
        }
        if (config.coloredWireOutline && blockEntity instanceof IPipeNode<?, ?> pipe) {
            if (pipe.getFrameMaterial() != null) {
                return ARGB.opaque(pipe.getFrameMaterial().getMaterialRGB());
            }
            if (pipe instanceof CableBlockEntity cable) {
                return ARGB.opaque(GTValues.VCM[GTUtil.getTierByVoltage(cable.getNodeData().getVoltage())]);
            }
            if (state.getBlock() instanceof MaterialPipeBlock<?, ?, ?> materialPipe) {
                return ARGB.opaque(materialPipe.material.getMaterialRGB());
            }
        }
        return NO_COLOR;
    }

    private static void render(List<Outline> outlines, BlockOutlineRenderState state, SubmitNodeCollector collector,
                               PoseStack poseStack, LevelRenderState levelState) {
        Vec3 cameraPos = levelState.cameraRenderState.pos;
        var gameRenderer = Minecraft.getInstance().gameRenderer;
        float width = gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth;

        for (Outline outline : outlines) {
            poseStack.pushPose();
            poseStack.translate(outline.pos.getX() - cameraPos.x, outline.pos.getY() - cameraPos.y,
                    outline.pos.getZ() - cameraPos.z);
            if (state.highContrast()) {
                collector.submitShapeOutline(poseStack, outline.shape, RenderTypes.lines(), 0xFF000000, 7,
                        state.isTranslucent());
                int color = outline.color == NO_COLOR ? 0xFF57FFE1 : outline.color;
                collector.submitShapeOutline(poseStack, outline.shape, RenderTypes.linesDepthBias(), color, width,
                        state.isTranslucent());
            } else {
                var type = gameRenderer.useImprovedTransparency() ? RenderTypes.linesTranslucentNoDepthWrite() :
                        RenderTypes.linesTranslucent();
                collector.submitShapeOutline(poseStack, outline.shape, type, ARGB.color(102, outline.color), width,
                        state.isTranslucent());
            }
            poseStack.popPose();
        }
    }

    private record Outline(BlockPos pos, VoxelShape shape, int color) {}
}
