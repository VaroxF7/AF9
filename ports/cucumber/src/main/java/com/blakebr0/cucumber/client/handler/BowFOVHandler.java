package com.blakebr0.cucumber.client.handler;

import com.blakebr0.cucumber.iface.ICustomBow;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;

public final class BowFOVHandler {
	@SubscribeEvent
	public void onFOVUpdate(ComputeFovModifierEvent event) {
		var entity = event.getPlayer();
		var stack = entity.getUseItem();

		if (!stack.isEmpty()) {
			var item = stack.getItem();
			if (item instanceof ICustomBow bow && bow.hasFOVChange()) {
				float f = Math.clamp((stack.getUseDuration(event.getPlayer()) - entity.getUseItemRemainingTicks()) * bow.getDrawSpeedMulti(stack) / 20.0F, 0.0F, 1.0F);

				event.setNewFovModifier(event.getNewFovModifier() - (f * f * 0.15F));
			}
		}
	}
}
