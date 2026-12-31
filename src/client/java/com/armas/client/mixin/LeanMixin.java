package com.armas.client.mixin;

import com.armas.client.Lean;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Los demás ven el cuerpo inclinado. */
@Mixin(AvatarRenderer.class)
public class LeanMixin {
	@Unique private static final RenderStateDataKey<Float> ARMAS_LEAN = RenderStateDataKey.create(() -> "armas:lean");
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
	private void armas$extract(Avatar who, AvatarRenderState state, float pt, CallbackInfo ci) { ((FabricRenderState) state).setData(ARMAS_LEAN, Lean.amount(who.getUUID(), pt)); }
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("RETURN"))
	private void armas$tilt(AvatarRenderState state, PoseStack pose, float body, float scale, CallbackInfo ci) {
		float k = ((FabricRenderState) state).getDataOrDefault(ARMAS_LEAN, 0f);
		if (k != 0) pose.rotateDegrees(Axis.ZP, -21 * k);
	}
}
