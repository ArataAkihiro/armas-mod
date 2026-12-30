package com.armas.mixin;

import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Quien está derribado, tumbado o deslizándose va por el suelo. La velocidad base se sincroniza sola, así que sirve de señal en todos los clientes. */
@Mixin(Player.class)
abstract class CrawlMixin {
	@Inject(method = "updatePlayerPose", at = @At("HEAD"), cancellable = true)
	private void armas$crawl(CallbackInfo ci) {
		Player p = (Player) (Object) this;
		if (com.armas.Stance.down(p) || p.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) < .04) { p.setPose(Pose.SWIMMING); ci.cancel(); }
	}
}
