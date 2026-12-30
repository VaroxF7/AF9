package com.blakebr0.cucumber.item.tool;

import com.blakebr0.cucumber.item.BaseItem;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ToolMaterial;

import java.util.function.Function;

public class BaseShovelItem extends BaseItem {
    private final float attackDamage;
    private final float attackSpeed;

    public BaseShovelItem(Identifier id, ToolMaterial material) {
        this(id, material, 1.5F, -3.0F, p -> p);
    }

    public BaseShovelItem(Identifier id, ToolMaterial material, Function<Properties, Properties> properties) {
        this(id, material, 1.5F, -3.0F, properties);
    }

    public BaseShovelItem(Identifier id, ToolMaterial material, float attackDamage, float attackSpeed, Function<Properties, Properties> properties) {
        super(id, properties.compose(p -> p.shovel(material, attackDamage, attackSpeed)));
        this.attackDamage = attackDamage + material.attackDamageBonus();
        this.attackSpeed = attackSpeed;
    }

    public float getAttackDamage() {
        return this.attackDamage;
    }

    public float getAttackSpeed() {
        return this.attackSpeed;
    }
}
