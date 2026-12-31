package com.armas.client.mixin;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Quedarse quieto en el prop hunt no debe estrechar la vista. */
@Mixin(AbstractClientPlayer.class)
public class FovMixin {
	@Inject(method = "getFieldOfViewModifier", at = @At("HEAD"), cancellable = true)
	private void armas$still(CallbackInfoReturnable<Float> cir) { var s = ((AbstractClientPlayer) (Object) this).getAttribute(Attributes.MOVEMENT_SPEED); if (s != null && s.hasModifier(com.armas.Armas.id("quieto"))) cir.setReturnValue(1f); }
}
