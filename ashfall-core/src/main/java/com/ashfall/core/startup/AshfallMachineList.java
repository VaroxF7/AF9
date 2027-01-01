package com.ashfall.core.startup;

import com.ashfall.core.startup.machines.AdvancedCircuitManufacturer;
import com.ashfall.core.startup.machines.AiMatrix;
import com.ashfall.core.startup.machines.AiTrainer;
import com.ashfall.core.startup.machines.AirConditioning;
import com.ashfall.core.startup.machines.AsteroidFission;
import com.ashfall.core.startup.machines.AtmosphericSimulation;
import com.ashfall.core.startup.machines.BioVat;
import com.ashfall.core.startup.machines.ChemicalPlant;
import com.ashfall.core.startup.machines.Cryogenics;
import com.ashfall.core.startup.machines.CwuServer;
import com.ashfall.core.startup.machines.DatacenterMachines;
import com.ashfall.core.startup.machines.DistillationFacility;
import com.ashfall.core.startup.machines.Dtpf;
import com.ashfall.core.startup.machines.DtpfModules;
import com.ashfall.core.startup.machines.ElectricImplosion;
import com.ashfall.core.startup.machines.Hile;
import com.ashfall.core.startup.machines.IndustrialCutter;
import com.ashfall.core.startup.machines.LargeWiremill;
import com.ashfall.core.startup.machines.LithoProcess;
import com.ashfall.core.startup.machines.LogisticsHub;
import com.ashfall.core.startup.machines.MeResonanceFabricator;
import com.ashfall.core.startup.machines.NaquadahExtractor;
import com.ashfall.core.startup.machines.OrbitalModules;
import com.ashfall.core.startup.machines.ParticleAccelerator;
import com.ashfall.core.startup.machines.Photolithography;
import com.ashfall.core.startup.machines.PlanetarySatellite;
import com.ashfall.core.startup.machines.PlasmaTransformer;
import com.ashfall.core.startup.machines.PrecisionFabricator;
import com.ashfall.core.startup.machines.QuadHatches;
import com.ashfall.core.startup.machines.QuantumComputer;
import com.ashfall.core.startup.machines.SanguiniteHearth;
import com.ashfall.core.startup.machines.SpaceElevator;
import com.ashfall.core.startup.machines.StagedAssembly;
import com.ashfall.core.startup.machines.VoidMining;
import com.ashfall.core.startup.machines.WaterFiltration;
import com.ashfall.core.startup.machines.WirelessEnergy;

/**
 * The machines in a fixed order: the creative tab and
 * the recipe viewers list them in registration order.
 */
public final class AshfallMachineList {

    private AshfallMachineList() {}

    public static void register() {
        AdvancedCircuitManufacturer.register();
        AirConditioning.register();
        AsteroidFission.register();
        AtmosphericSimulation.register();
        BioVat.register();
        ChemicalPlant.register();
        Cryogenics.register();
        CwuServer.register();
        DatacenterMachines.register();
        DistillationFacility.register();
        Dtpf.register();
        DtpfModules.register();
        ElectricImplosion.register();
        Hile.register();
        AiTrainer.register();
        AiMatrix.register();
        QuantumComputer.register();
        IndustrialCutter.register();
        LargeWiremill.register();
        NaquadahExtractor.register();
        LithoProcess.register();
        LogisticsHub.register();
        MeResonanceFabricator.register();
        OrbitalModules.register();
        ParticleAccelerator.register();
        Photolithography.register();
        PlanetarySatellite.register();
        PlasmaTransformer.register();
        PrecisionFabricator.register();
        QuadHatches.register();
        SanguiniteHearth.register();
        SpaceElevator.register();
        StagedAssembly.register();
        VoidMining.register();
        WaterFiltration.register();
        WirelessEnergy.register();
    }
}
