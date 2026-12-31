package com.armas.client.mixin;

import com.armas.Stance;
import com.armas.client.GunClient;
import com.armas.client.Lean;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow @Final private Quaternionf rotation;
	@Shadow private Entity entity;
	@Shadow private Vec3 position;
	@Shadow private int matrixPropertiesDirty;
	@Shadow protected abstract void setPosition(Vec3 at);

	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void armas$zoom(float pt, CallbackInfoReturnable<Float> cir) {
		float zoom = GunClient.zoom(pt);
		if (zoom > 1) cir.setReturnValue((float) Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(cir.getReturnValue()) / 2) / zoom)));
	}
	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void armas$lean(float pt, CallbackInfo ci) {
		var mc = Minecraft.getInstance();
		if (entity != null && entity == mc.player && com.armas.client.Disguise.mine()) { setPosition(position.add(com.armas.game.PropHunt.view(mc.player).subtract(mc.player.getEyePosition()))); return; }
		if (entity == null || entity != mc.player || !mc.options.getCameraType().isFirstPerson()) return;
		float jolt = GunClient.jolt(pt);
		if (jolt != 0) { rotation.rotateZ((float) Math.toRadians(jolt)); rotation.rotateX((float) Math.toRadians(Math.abs(jolt) * .45f)); matrixPropertiesDirty |= 3; }
		float k = Lean.amount(entity.getUUID(), pt);
		if (k == 0) return;
		setPosition(position.add(Stance.shift(mc.player, k)));
		rotation.rotateZ((float) Math.toRadians(-11 * k)); matrixPropertiesDirty |= 3;
	}
}
