package com.armas.client.mixin;

import com.armas.client.GunClient;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Al apuntar el arma no se retrasa respecto al giro de la vista. */
@Mixin(FirstPersonHandsAndItems.class)
public class SwayMixin {
	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void armas$steady(LocalPlayer player, float pt, FirstPersonHandsAndItemsRenderState s, CallbackInfo ci) {
		com.armas.client.Reloading.extract(player, s, pt);
		float a = GunClient.ads(pt);
		s.xBob = Mth.lerp(a, s.xBob, s.viewXRot);
		s.yBob = Mth.lerp(a, s.yBob, s.viewYRot);
	}
}
