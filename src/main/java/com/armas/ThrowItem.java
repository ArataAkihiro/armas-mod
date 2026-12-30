package com.armas;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** Granada: clic derecho la lanza. */
public class ThrowItem extends Item {
	public final String id;
	public ThrowItem(String id, Properties p) { super(p); this.id = id; }
	@Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer p) Grenades.toss(p, player.getItemInHand(hand));
		return InteractionResult.SUCCESS;
	}
}
