package com.armas.mixin;

import com.armas.Bots;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Los bots no tienen cliente que los mueva: lo hace el servidor. */
@Mixin(Player.class)
abstract class BotMixin {
	@Inject(method = "isClientAuthoritative", at = @At("HEAD"), cancellable = true)
	private void armas$bot(CallbackInfoReturnable<Boolean> cir) { if (Bots.is((Player) (Object) this)) cir.setReturnValue(false); }
}
