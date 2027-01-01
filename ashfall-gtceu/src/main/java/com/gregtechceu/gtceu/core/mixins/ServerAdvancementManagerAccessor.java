package com.gregtechceu.gtceu.core.mixins;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementTree;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerAdvancementManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(ServerAdvancementManager.class)
public interface ServerAdvancementManagerAccessor {

    @Mutable
    @Accessor("advancements")
    void gtceu$setAdvancements(Map<Identifier, AdvancementHolder> advancements);

    @Mutable
    @Accessor("tree")
    void gtceu$setTree(AdvancementTree tree);
}
