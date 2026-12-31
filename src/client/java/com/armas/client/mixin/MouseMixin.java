package com.armas.client.mixin;

import com.armas.client.GunClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MouseHandler.class)
public class MouseMixin {
	@Redirect(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void armas$sensitivity(LocalPlayer player, double x, double y) {
		float zoom = GunClient.zoom(1);
		float k = GunClient.sensitivity(); player.turn(x / zoom * k, y / zoom * k);
	}
}
