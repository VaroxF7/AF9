package com.ashfall.core.machine;

import com.ashfall.core.machine.console.SidePanelsPage;
import com.ashfall.core.startup.AshfallMachines;
import com.ashfall.core.AshfallCore;
import com.ashfall.core.litho.Coolant;
import com.ashfall.core.litho.LithoMode;
import com.ashfall.core.machine.console.ScannerConsoleWidget;
import com.ashfall.core.registry.AshfallBlocks;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.multiblock.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.utils.ResearchManager;

import com.ashfall.core.ui.LabelWidget;
import com.ashfall.core.ui.Widget;

import com.gregtechceu.gtceu.api.multiblock.util.BlockInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Controller logic of the versioned lithography machines (structures and recipes are defined in KubeJS): the
 * Photolithography Line (Mk1, {@link #MK1}) and the Photolithography Scanner (Mk2, {@link #MK2}).
 * <p>
 * One recipe type per {@link LithoMode}; the active one is GT's machine mode (GT's mode tab). Vacuum, break roll and
 * counters come from {@link LithoMachine}.
 * <p>
 * Versions, like the Assembly Line's length: every version has one more lens slice (Mk1: a tempered-glass lens
 * element; Mk2: a window section of cleanroom glass) and, on the Mk1, a light source block that allows it. A version
 * runs the modes up to its own level; lower modes run faster and break less. The Mk2 keeps its ArF laser in a slot of
 * its screen instead ({@link PhotolithographyScannerMachine}).
 */
public class PhotolithographyLineMachine extends LithoMachine {

    /**
     * What makes a versioned lithography machine.
     *
     * @param modes           the modes, in version order (version n runs the first n)
     * @param lensBlock       the lens block the version is counted by
     * @param lensPerSlice    lens blocks in one lens slice
     * @param lensSlicesV1    lens slices of version 1 (one more per version)
     * @param aislesPerSlice  aisles of the repeatable lens aisle one slice takes (the preview pages' length step)
     * @param lights          light source blocks, lowest first; none: the light source is not part of the structure
     * @param lightCaps       highest version each light source allows
     * @param vacuumLevelBase vacuum level of "version 0": the pump-down takes 10 s x (base + version)
     * @param titleKey        console title
     */
    public record Spec(List<LithoMode> modes, Identifier lensBlock, int lensPerSlice, int lensSlicesV1,
                       int aislesPerSlice, Identifier[] lights, int[] lightCaps, int vacuumLevelBase,
                       String titleKey) {

        public int maxVersion() {
            return modes.size();
        }

        /** Whether the light source is a block of the structure (and caps the version). */
        public boolean hasLightBlocks() {
            return lights.length > 0;
        }

        /** Light source a version needs at least (the preview pages show it); only with light blocks. */
        public Identifier lightSourceFor(int version) {
            for (int i = 0; i < lightCaps.length; i++) {
                if (version <= lightCaps[i]) return lights[i];
            }
            return lights[lights.length - 1];
        }
    }

    private static final Identifier PURPLE_LAMP = Identifier.fromNamespaceAndPath("gtceu", "purple_lamp");
    private static final Identifier KRF_LASER = AshfallBlocks.KRF_EXCIMER_LASER.getId();
    private static final Identifier ARF_LASER = AshfallBlocks.ARF_EXCIMER_LASER.getId();

    /**
     * Mk1, the Photolithography Line: 350, 200 and 100 nm. 3-5 tempered-glass lens slices; mercury lamp (GT's purple
     * lamp) V1, KrF excimer laser V2, ArF excimer laser V3. Vacuum levels 1-3.
     */
    public static final Spec MK1 = new Spec(LithoMode.LINE_MODES, Identifier.fromNamespaceAndPath("gtceu", "tempered_glass"), 1,
            3, 1, new Identifier[] { PURPLE_LAMP, KRF_LASER, ARF_LASER }, new int[] { 1, 2, 3 }, 0,
            "ashfall.litho.console.title");
    /**
     * Mk2, the Photolithography Scanner: 80 and 65 nm. A cleanroom tube 3 x 3, 10 long at version 1 and 12 at version
     * 2: its window sections (2 aisles of cleanroom glass, 4 blocks) are the slices, 2 at version 1 and one more per
     * version, the back window run repeating 2 aisles a version. Its ArF excimer laser sits in its screen's slot, not in
     * the structure. Vacuum levels 4-5 (it continues after the line's 3).
     */
    public static final Spec MK2 = new Spec(LithoMode.SCANNER_MODES,
            Identifier.fromNamespaceAndPath("gtceu", "cleanroom_glass"), 4, 2, 2, new Identifier[0], new int[0], 3,
            "ashfall.scanner.console.title");

    /**
     * A machine above the mode's level runs it faster ({@link LithoMode#speedFactor}); the lower break chance is part
     * of the break roll. Before the overclock.
     */
    public static final RecipeModifier LITHO_VERSION = (machine, recipe) -> {
        if (!(machine instanceof PhotolithographyLineMachine line)) {
            return RecipeModifier.nullWrongType(PhotolithographyLineMachine.class, machine);
        }
        LithoMode mode = LithoMode.of(recipe.recipeType);
        if (mode == null) return ModifierFunction.IDENTITY;
        // a version above the mode and every doubling of the air conditioning above its heat load speed it up
        double factor = LithoMode.speedFactor(line.surplusFor(mode)) *
                Math.pow(Coolant.TIME_FACTOR, line.coolingSteps(mode));
        // a mode one version above the machine's own, exposed twice (multi-patterning)
        if (line.isMultiPatterned(mode)) factor *= LithoMode.MULTI_PATTERNING_TIME;
        if (Math.abs(factor - 1) < 1e-9) return ModifierFunction.IDENTITY;
        return ModifierFunction.builder().durationMultiplier(factor).build();
    };

    private final Spec spec;
    // rebuilt on every structure check
    private int version;
    // highest version the light source in the structure allows; rebuilt with the version
    private int lightCap;

    /** The Mk1 line (the KubeJS definition of photolithography_line). */
    public PhotolithographyLineMachine(BlockEntityCreationInfo holder) {
        this(holder, MK1);
    }

    public PhotolithographyLineMachine(BlockEntityCreationInfo holder, Spec spec) {
        super(holder);
        this.spec = spec;
    }

    public Spec getSpec() {
        return spec;
    }

    @Override
    public List<LithoMode> getModes() {
        return spec.modes();
    }

    @Override
    public boolean canPrint(LithoMode mode) {
        // multi-patterning lets a machine run the mode one version above its own
        return spec.modes().contains(mode) && getVersion() > 0 &&
                mode.level() <= getVersion() + (isMultiPatterning() ? 1 : 0);
    }

    @Override
    public boolean canMultiPattern() {
        return true;
    }

    @Override
    public int surplusFor(LithoMode mode) {
        return Math.max(0, getVersion() - mode.level());
    }

    /** The bigger the machine, the longer the pump-down: 10 s per level. */
    @Override
    protected int vacuumLevel() {
        return spec.vacuumLevelBase() + getVersion();
    }

    @Override
    public String titleKey() {
        return spec.titleKey();
    }

    //////////////////////////////////////
    // ********** Version ***********//
    //////////////////////////////////////

    @Override
    protected void onStructureFormed() {
        super.onStructureFormed();
        version = detectVersion();
    }

    @Override
    protected void onStructureInvalid() {
        super.onStructureInvalid();
        version = 0;
        lightCap = 0;
    }

    /**
     * Highest version the light source block allows (1 mercury lamp, 2 KrF, 3 ArF), 0 while not formed; machines
     * without light blocks (the scanner keeps its laser in a slot) allow every version.
     */
    public int getLightCap() {
        return isFormed() ? lightCap : 0;
    }

    /** min(lens slices - (V1 slices - 1), light source cap), 1 to the last version; 0 while not formed. Without light
     * blocks the lens slices alone. */
    @Override
    public int getVersion() {
        return isFormed() ? version : 0;
    }

    private int detectVersion() {
        Block lens = BuiltInRegistries.BLOCK.getValue(spec.lensBlock());
        int lensBlocks = 0;
        int lightCap = spec.hasLightBlocks() ? 0 : spec.maxVersion();
        for (BlockInfo info : getDefaultPatternState().getCache().values()) {
            Block block = info.getBlockState().getBlock();
            if (block == lens) {
                lensBlocks++;
                continue;
            }
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            for (int i = 0; i < spec.lights().length; i++) {
                if (spec.lights()[i].equals(id)) lightCap = Math.max(lightCap, spec.lightCaps()[i]);
            }
        }
        this.lightCap = lightCap;
        int slices = lensBlocks / Math.max(1, spec.lensPerSlice());
        int byLens = slices - spec.lensSlicesV1() + 1;
        return Math.max(1, Math.min(spec.maxVersion(), Math.min(byLens, Math.max(1, lightCap))));
    }

    //////////////////////////////////////
    // ************ GUI *************//
    //////////////////////////////////////

    /**
     * The screen of the line and the scanner alike ({@link ScannerConsoleWidget}: exposure field and panel, the process
     * and system panels beside the player inventory, like the orbital station); GT's side tabs stay.
     */
    @Override
    protected boolean hasSidePanels() {
        return true;
    }

    @Override
    protected Widget createUIWidget() {
        return new SidePanelsPage(ScannerConsoleWidget.createPage(this), ScannerConsoleWidget.class, ScannerConsoleWidget.SidePanel::new);
    }

}
