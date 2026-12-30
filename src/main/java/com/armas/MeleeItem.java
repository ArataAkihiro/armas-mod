package com.armas;

import net.minecraft.world.item.Item;

/** Cuchillo o sartén. */
public class MeleeItem extends Item {
	public final String id; public final float damage; public final int cooldown;
	public MeleeItem(String id, float damage, int cooldown, Properties p) { super(p); this.id = id; this.damage = damage; this.cooldown = cooldown; }
}
