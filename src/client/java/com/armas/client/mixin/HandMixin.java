package com.armas.client.mixin;

import com.armas.GunItem;
import com.armas.client.GunClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public class HandMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void armas$hide(PlayerRenderState ps, FirstPersonHandsAndItemsRenderState s, float pt, float xRot, InteractionHand hand, float attack, ItemStack stack, float height, PoseStack pose, SubmitNodeCollector out, int light, CallbackInfo ci) {
		if (GunClient.overlay(pt)) ci.cancel();
	}

	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
	private void armas$aim(PlayerRenderState ps, FirstPersonHandsAndItemsRenderState s, float pt, float xRot, InteractionHand hand, float attack, ItemStack stack, float height, PoseStack pose, SubmitNodeCollector out, int light, CallbackInfo ci) {
		if (hand != InteractionHand.MAIN_HAND || !(stack.getItem() instanceof GunItem)) return;
		float a = GunClient.ads(pt), k = GunClient.kick(pt);
		// Altura de la línea de mira en el modelo (1/16) con la escala .62 de primera persona
		String sight = GunItem.attachment(stack, 'S');
		float eye = sight.equals("reddot") || sight.equals("holo") ? 12.5f : 11.9f;
		pose.translate(-.56f * a - .14f * (1 - a), (.52f - (eye / 16 - .5f) * .62f) * a + .15f * (1 - a), k * .07f);
		pose.rotateDegrees(Axis.XP, k * (1.5f - a));
		float r = GunClient.reloadProgress(pt);
		if (r > 0) com.armas.client.Reloading.pose(pose, r);
	}
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void armas$mag(PlayerRenderState ps, FirstPersonHandsAndItemsRenderState s, float pt, float xRot, InteractionHand hand, float attack, ItemStack stack, float height, PoseStack pose, SubmitNodeCollector out, int light, CallbackInfo ci) {
		if (hand == InteractionHand.MAIN_HAND && stack.getItem() instanceof GunItem) com.armas.client.Reloading.part(pose, out, light, GunClient.reloadProgress(pt));
	}
}
