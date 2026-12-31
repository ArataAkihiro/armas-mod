package com.armas.client;

import com.armas.Armas;
import com.armas.Vehicle;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/** Los vehículos son modelos de objeto a gran escala, con el morro hacia -Z. */
public final class VehicleRenderer extends EntityRenderer<Vehicle, VehicleRenderer.State> {
	public static final class State extends EntityRenderState { final ItemStackRenderState item = new ItemStackRenderState(); float yaw, tilt, scale; boolean plane; }
	private final ItemModelResolver items;
	public VehicleRenderer(EntityRendererProvider.Context c) { super(c); items = c.getItemModelResolver(); shadowRadius = .9f; }

	@Override public State createRenderState() { return new State(); }
	@Override protected AABB getBoundingBoxForCulling(Vehicle v, float pt) { return super.getBoundingBoxForCulling(v, pt).inflate(v.plane() ? 14 : 2); }
	@Override public void extractRenderState(Vehicle v, State s, float pt) {
		super.extractRenderState(v, s, pt);
		s.yaw = Mth.rotLerp(pt, v.yRotO, v.getYRot()); s.plane = v.plane();
		s.tilt = v.kind.id().equals("moto") ? Mth.lerp(pt, v.oTilt, v.tilt) : -Mth.lerp(pt, v.oTilt, v.tilt) * .15f;
		s.scale = switch (v.kind.id()) { case "avion" -> 8; case "moto" -> 1; default -> 2; };
		items.updateForNonLiving(s.item, new ItemStack(Armas.ITEMS.get(v.kind.id())), ItemDisplayContext.NONE, v);
	}
	@Override public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState cam) {
		pose.pushPose();
		pose.rotateDegrees(Axis.YP, 180 - s.yaw); pose.rotateDegrees(Axis.ZP, -s.tilt);
		pose.scale(s.scale, s.scale, s.scale);
		if (!s.plane) pose.translate(0, .5f, 0);
		s.item.submit(pose, out, s.lightCoords, OverlayTexture.NO_OVERLAY, s.outlineColor);
		pose.popPose();
		super.submit(s, pose, out, cam);
	}
}
