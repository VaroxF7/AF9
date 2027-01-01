package com.ashfall.core.client;

import com.ashfall.core.client.render.ServerRackRender;
import com.ashfall.core.AshfallCore;
import com.ashfall.core.client.render.BioVatRender;
import com.ashfall.core.client.render.FiltrationBasinRender;
import com.ashfall.core.client.render.ForceFieldRender;
import com.ashfall.core.client.render.HearthTurntableRender;
import com.ashfall.core.client.render.LaserEngraverRender;
import com.ashfall.core.client.render.LightRingRender;
import com.ashfall.core.client.render.SawBladeRender;
import com.ashfall.core.client.render.SpaceElevatorRender;
import com.ashfall.core.client.render.WireDrawRender;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/** Client side: the animated parts of the machines. */
@Mod(value = AshfallCore.MOD_ID, dist = Dist.CLIENT)
public final class AshfallClient {

    public AshfallClient(IEventBus modBus) {
        // the render types must exist before the machine models are read
        LightRingRender.register();
        SpaceElevatorRender.register();
        LaserEngraverRender.register();
        HearthTurntableRender.register();
        SawBladeRender.register();
        WireDrawRender.register();
        FiltrationBasinRender.register();
        BioVatRender.register();
        ForceFieldRender.register();
        ServerRackRender.register();
    }
}
