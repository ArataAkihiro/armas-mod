package com.armas.client;

import com.armas.Armas;
import com.armas.Net;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Casquillos que saltan y ruedan, y agujeros de bala. Solo dibujo: cada cliente hace los suyos. */
public final class Shells {
	private static final int CASES = 70, HOLES = 120, LIFE = 100;
	private static final class Case { Vec3 at, was, vel; float spin, turn; int age; boolean down; boolean fat; }
	private record Hole(Vec3 at, Direction face, int mat, long born) {}
	private static final List<Case> ALL = new ArrayList<>();
	private static final List<Hole> MARKS = new ArrayList<>();
	private static final ItemStackRenderState BRASS = new ItemStackRenderState(), RED = new ItemStackRenderState();
	private static int lastPing;

	static void init() { LevelRenderEvents.COLLECT_SUBMITS.register(Shells::draw); }
	static void clear() { ALL.clear(); MARKS.clear(); }
	// Para las pruebas
	public static int cases() { return ALL.size(); }
	public static int holes() { return MARKS.size(); }
	static ItemStack item(String model) { ItemStack s = new ItemStack(Armas.ITEMS.get("ammo_9")); s.set(DataComponents.ITEM_MODEL, Armas.id(model)); return s; }

	/** Sale por la derecha del arma de quien dispara. */
	static void eject(LivingEntity who, boolean fat) {
		var mc = Minecraft.getInstance(); if (mc.player == null || who.distanceTo(mc.player) > 30) return;
		var r = mc.level.getRandom(); Vec3 look = who.getLookAngle(), right = new Vec3(-look.z, 0, look.x).normalize();
		boolean own = who == mc.player && mc.options.getCameraType().isFirstPerson(); double a = own ? GunClient.ads(1) : 0;
		Case c = new Case(); c.at = c.was = who.getEyePosition().add(look.scale(own ? .55 : .5)).add(right.scale(.3 - .2 * a)).add(0, -.2, 0); c.fat = fat;
		c.vel = right.scale(.11 + r.nextFloat() * .06).add(0, .13 + r.nextFloat() * .06, 0).add(look.scale(-.02)).add(who.getDeltaMovement().multiply(.8, 0, .8)); c.spin = 40 + r.nextFloat() * 50; c.turn = r.nextFloat() * 360;
		if (ALL.size() >= CASES) ALL.removeFirst();
		ALL.add(c);
	}
	static void impact(Net.Impact m) {
		var mc = Minecraft.getInstance(); if (mc.level == null) return;
		Direction d = Direction.from3DDataValue(Math.clamp(m.face(), 0, 5)); Vec3 at = new Vec3(m.x(), m.y(), m.z()), n = d.getUnitVec3(); var r = mc.level.getRandom();
		if (MARKS.size() >= HOLES) MARKS.removeFirst();
		if (m.mat() != 3) MARKS.add(new Hole(at.add(n.scale(.004 + r.nextFloat() * .004)), d, m.mat(), System.currentTimeMillis()));
		var state = mc.level.getBlockState(BlockPos.containing(at.subtract(n.scale(.05)))); if (state.isAir()) return;
		var dust = new BlockParticleOption(ParticleTypes.BLOCK, state);
		int bits = m.mat() == 3 ? 14 : m.mat() == 2 ? 9 : 6;
		for (int i = 0; i < bits; i++) mc.level.addParticle(dust, at.x + n.x * .05, at.y + n.y * .05, at.z + n.z * .05, n.x * .15 + (r.nextFloat() - .5) * .2, n.y * .15 + r.nextFloat() * .15, n.z * .15 + (r.nextFloat() - .5) * .2);
		if (m.mat() == 1) for (int i = 0; i < 6; i++) mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, n.x * .4 + (r.nextFloat() - .5) * .6, n.y * .4 + (r.nextFloat() - .3) * .6, n.z * .4 + (r.nextFloat() - .5) * .6);
		if (m.mat() == 0) mc.level.addParticle(ParticleTypes.POOF, at.x + n.x * .1, at.y + n.y * .1, at.z + n.z * .1, n.x * .06, n.y * .06 + .01, n.z * .06);
		if (m.mat() == 4) for (int i = 0; i < 3; i++) mc.level.addParticle(ParticleTypes.POOF, at.x, at.y + .05, at.z, (r.nextFloat() - .5) * .04, .1 + r.nextFloat() * .08, (r.nextFloat() - .5) * .04);
	}
	static void tick(Minecraft mc) {
		if (mc.level == null) { clear(); return; }
		for (Case c : ALL) {
			c.was = c.at; c.age++;
			if (c.down) continue;
			c.vel = c.vel.add(0, -.04, 0).scale(.98); Vec3 to = c.at.add(c.vel); BlockPos b = BlockPos.containing(to); var shape = mc.level.getBlockState(b).getCollisionShape(mc.level, b);
			if (!shape.isEmpty() && to.y - b.getY() < shape.max(Direction.Axis.Y)) {
				if (c.vel.y < 0 && c.at.y >= b.getY() + shape.max(Direction.Axis.Y) - .15) {
					to = new Vec3(to.x, b.getY() + shape.max(Direction.Axis.Y) + .015, to.z);
					if (c.vel.y < -.09 && GunClient.ticks - lastPing > 1 && mc.player.position().distanceTo(to) < 9) { lastPing = GunClient.ticks; mc.level.playLocalSound(to.x, to.y, to.z, com.armas.Sounds.get("casing"), net.minecraft.sounds.SoundSource.PLAYERS, .35f, .95f + mc.level.getRandom().nextFloat() * .15f, false); }
					if (c.vel.y > -.07) c.down = true;
					c.vel = new Vec3(c.vel.x * .5, -c.vel.y * .4, c.vel.z * .5); c.spin *= .5f;
				} else { c.vel = new Vec3(-c.vel.x * .3, c.vel.y, -c.vel.z * .3); to = c.at; }
			}
			c.at = to; c.turn += c.spin;
		}
		ALL.removeIf(c -> c.age > LIFE); long now = System.currentTimeMillis(); MARKS.removeIf(h -> now - h.born > 14000);
	}

	private static int light(Minecraft mc, BlockPos b) { return mc.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, b) << 4 | mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, b) << 20; }
	private static void draw(LevelRenderContext ctx) {
		var mc = Minecraft.getInstance(); if (mc.level == null || ALL.isEmpty() && MARKS.isEmpty()) return;
		Vec3 cam = ctx.levelState().cameraRenderState.pos; var pose = ctx.poseStack(); float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		if (BRASS.isEmpty()) { mc.getItemModelResolver().updateForTopItem(BRASS, item("casing"), ItemDisplayContext.NONE, mc.level, null, 0); mc.getItemModelResolver().updateForTopItem(RED, item("casing_12"), ItemDisplayContext.NONE, mc.level, null, 0); }
		for (Case c : ALL) {
			Vec3 at = c.was.lerp(c.at, pt).subtract(cam); BlockPos b = BlockPos.containing(c.at);
			pose.pushPose(); pose.translate(at.x, at.y, at.z); pose.rotateDegrees(Axis.YP, c.turn + (c.down ? 0 : c.spin * pt)); if (!c.down) pose.rotateDegrees(Axis.XP, c.turn * 1.3f);
			pose.scale(.12f, .12f, .12f); pose.translate(0, c.down ? 0 : .1, 0);
			(c.fat ? RED : BRASS).submit(pose, ctx.submitNodeCollector(), light(mc, b), OverlayTexture.NO_OVERLAY, 0);
			pose.popPose();
		}
		if (MARKS.isEmpty()) return;
		long now = System.currentTimeMillis(); var list = List.copyOf(MARKS);
		ctx.submitNodeCollector().submitCustomGeometry(pose, RenderTypes.debugQuads(), (q, out) -> {
			for (Hole h : list) {
				Vec3 at = h.at.subtract(cam); if (at.lengthSqr() > 1600) continue;
				Vec3 n = h.face.getUnitVec3(), u = Math.abs(n.y) > .5 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0), v = n.cross(u); float a = Math.min(1, (14000 - (now - h.born)) / 3000f);
				for (int ring = 0; ring < 2; ring++) {
					double s = ring == 0 ? .055 : .028; int g = ring == 0 ? h.mat == 1 ? 150 : h.mat == 2 ? 70 : 60 : 14, al = (int) (a * (ring == 0 ? 110 : 235)); Vec3 o = at.add(n.scale(ring * .002));
					Vec3[] p = {o.add(u.scale(-s)).add(v.scale(-s)), o.add(u.scale(-s)).add(v.scale(s)), o.add(u.scale(s)).add(v.scale(s)), o.add(u.scale(s)).add(v.scale(-s))};
					for (int i = 0; i < 4; i++) out.addVertex(q, (float) p[i].x, (float) p[i].y, (float) p[i].z).setColor(g, g, g, al);
					for (int i = 3; i >= 0; i--) out.addVertex(q, (float) p[i].x, (float) p[i].y, (float) p[i].z).setColor(g, g, g, al);
				}
			}
		});
	}
}
