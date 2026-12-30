package com.armas.client.mixin;

import com.armas.client.GunClient;
import net.minecraft.client.entity.ClientAvatarState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Al apuntar desaparece el vaivén de andar, en la cámara y en el arma. */
@Mixin(ClientAvatarState.class)
public class BobMixin {
	@Inject(method = "getInterpolatedBob", at = @At("RETURN"), cancellable = true)
	private void armas$steady(float pt, CallbackInfoReturnable<Float> cir) {
		float a = GunClient.ads(pt);
		if (a > 0) cir.setReturnValue(cir.getReturnValue() * (1 - a));
	}
}
