package com.armas.mixin;

import com.armas.Inv;
import com.armas.game.Game;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Al pasar por encima solo se coge lo que tiene sitio y mejora lo que llevas; el resto, a mano. */
@Mixin(ItemEntity.class)
abstract class PickupMixin {
	@Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
	private void armas$touch(Player p, CallbackInfo ci) {
		if (p instanceof ServerPlayer s && Game.active() && !Inv.auto(s, (ItemEntity) (Object) this)) ci.cancel();
	}
}
