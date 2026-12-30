package com.armas;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;

/** Vendas y botiquines: mantener clic derecho. */
public class HealItem extends Item {
	private final int ticks;
	private final float amount;

	public HealItem(int ticks, float amount, Properties p) { super(p); this.ticks = ticks; this.amount = amount; }

	@Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player.getHealth() >= player.getMaxHealth()) return InteractionResult.FAIL;
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}
	@Override public int getUseDuration(ItemStack stack, LivingEntity user) { return ticks; }
	@Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return ItemUseAnimation.BRUSH; }
	@Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
		if (!level.isClientSide()) user.heal(amount);
		stack.shrink(1);
		return stack;
	}
}
