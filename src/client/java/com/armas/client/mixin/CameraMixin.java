package com.armas.client.mixin;

import com.armas.client.GunClient;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public class CameraMixin {
	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void armas$zoom(float pt, CallbackInfoReturnable<Float> cir) {
		float zoom = GunClient.zoom(pt);
		if (zoom > 1) cir.setReturnValue((float) Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(cir.getReturnValue()) / 2) / zoom)));
	}
}
